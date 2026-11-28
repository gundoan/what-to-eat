package com.whattoeat.room.application;

import static com.whattoeat.room.application.Concurrently.runAllAtOnce;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import com.whattoeat.IntegrationTest;
import com.whattoeat.common.error.BusinessException;
import com.whattoeat.common.error.ErrorCode;
import com.whattoeat.room.application.RoomResults.CreatedRoom;
import com.whattoeat.room.application.RoomState.MenuItem;
import com.whattoeat.room.domain.PhaseDurations;
import com.whattoeat.room.domain.Room;
import com.whattoeat.room.domain.RoomStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class MergeConcurrencyTest {

	@Autowired
	RoomService roomService;

	@Autowired
	RoomPhaseService phaseService;

	@Autowired
	ProposalService proposalService;

	@Autowired
	MergeService mergeService;

	@Test
	@DisplayName("50명이 동시에 합치기 끝냄을 눌러도 모두 성공하고, 투표 단계로 정확히 한 번 넘어간다")
	void everyoneFinishingAtOnceMovesOnExactlyOnce() throws Exception {
		MergingRoom room = mergingRoom(Room.MAX_PARTICIPANTS, i -> "메뉴" + i);

		List<Callable<Void>> finishes = new ArrayList<>();
		for (String token : room.tokens()) {
			finishes.add(() -> {
				mergeService.finish(room.code(), token);
				return null;
			});
		}
		runAllAtOnce(finishes);

		RoomState state = state(room);
		assertThat(state.status()).isEqualTo(RoomStatus.VOTING);
		assertThat(state.menus()).hasSize(Room.MAX_PARTICIPANTS);
	}

	@Test
	@DisplayName("10명이 동시에 같은 메뉴로 '이 메뉴로 하기'를 해도 모두 성공하고, 그 메뉴 하나만 남는다")
	void concurrentMovesIntoSameMenuAllSucceed() throws Exception {
		MergingRoom room = mergingRoom(11, i -> "메뉴" + i);
		String target = menuIdOf(room, 0);

		List<Callable<Void>> moves = new ArrayList<>();
		for (String token : room.tokens().subList(1, 11)) {
			moves.add(() -> {
				mergeService.mergeInto(room.code(), token, target);
				return null;
			});
		}
		runAllAtOnce(moves); // 하나라도 실패하면 예외로 테스트가 실패한다

		RoomState state = state(room);
		assertThat(state.menus()).extracting(MenuItem::id).containsExactly(target);
		assertThat(state.mergeGroups()).hasSize(10);
	}

	@Test
	@DisplayName("두 사람이 동시에 서로의 메뉴로 '이 메뉴로 하기'를 해도 하나만 성공한다 (두 메뉴가 함께 사라지지 않는다)")
	void crossMovesLetOnlyOneSucceed() throws Exception {
		MergingRoom room = mergingRoom(3, i -> "메뉴" + i);
		String first = menuIdOf(room, 0);
		String second = menuIdOf(room, 1);
		AtomicInteger succeeded = new AtomicInteger();
		AtomicInteger rejected = new AtomicInteger();

		runAllAtOnce(List.of(moveCounting(room, room.tokens().get(0), second, succeeded, rejected),
				moveCounting(room, room.tokens().get(1), first, succeeded, rejected)));

		assertThat(succeeded).hasValue(1);
		assertThat(rejected).hasValue(1);
		assertThat(state(room).menus()).hasSize(2);
		assertThat(state(room).mergeGroups()).hasSize(1);
	}

	/**
	 * 옮기고, 성공하면 succeeded를, "다른 메뉴가 들어와 있다"로 거절되면 rejected를 센다. 다른 예외는 테스트를 실패시킨다.
	 * 방을 잠그고 차례로 처리하므로, 먼저 된 쪽 때문에 뒤의 쪽 메뉴에는 이미 다른 메뉴가 들어와 있다.
	 */
	private Callable<Void> moveCounting(MergingRoom room, String token, String target, AtomicInteger succeeded,
			AtomicInteger rejected) {
		return () -> {
			try {
				mergeService.mergeInto(room.code(), token, target);
				succeeded.incrementAndGet();
			}
			catch (BusinessException e) {
				assertThat(e.errorCode()).isEqualTo(ErrorCode.MENU_HAS_JOINERS);
				rejected.incrementAndGet();
			}
			return null;
		};
	}

	private String menuIdOf(MergingRoom room, int person) {
		return roomService.getRoom(room.code(), room.tokens().get(person)).me().menuId();
	}

	/** people명이 각자 메뉴를 내서 합치기 단계가 된 방. 첫 번째 토큰이 방장이다. */
	private MergingRoom mergingRoom(int people, IntFunction<String> menuOf) {
		CreatedRoom created = roomService.create(PhaseDurations.defaults());
		List<String> tokens = new ArrayList<>(List.of(created.token()));
		for (int i = 1; i < people; i++) {
			tokens.add(roomService.join(created.code(), null).newToken());
		}
		phaseService.advanceByHost(created.code(), created.token(), RoomStatus.WAITING, null);
		for (int i = 0; i < people; i++) {
			proposalService.propose(created.code(), tokens.get(i), menuOf.apply(i));
		}
		MergingRoom room = new MergingRoom(created.code(), tokens);
		assertThat(state(room).status()).isEqualTo(RoomStatus.MERGING);
		return room;
	}

	private RoomState state(MergingRoom room) {
		return roomService.getRoom(room.code(), room.tokens().getFirst()).room();
	}

	private record MergingRoom(String code, List<String> tokens) {
	}

}
