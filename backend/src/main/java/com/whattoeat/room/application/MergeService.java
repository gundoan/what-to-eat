package com.whattoeat.room.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.whattoeat.common.error.BusinessException;
import com.whattoeat.common.error.ErrorCode;
import com.whattoeat.room.domain.Menu;
import com.whattoeat.room.domain.MenuRepository;
import com.whattoeat.room.domain.MergeGroup;
import com.whattoeat.room.domain.MergeGroupRepository;
import com.whattoeat.room.domain.MergeRules;
import com.whattoeat.room.domain.Participant;
import com.whattoeat.room.domain.ParticipantRepository;
import com.whattoeat.room.domain.Room;
import com.whattoeat.room.domain.RoomStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 합치기 단계에서 참여자가 하는 일: "이 메뉴로 하기"(내 메뉴를 다른 메뉴에 넣기)와 "합치기 끝냄".
 * 할 때마다 방의 모두가 끝냈는지 확인해서, 모두 끝냈으면 바로 다음 단계로 넘어간다.
 */
@Service
public class MergeService {

	private final ParticipantRepository participantRepository;

	private final MenuRepository menuRepository;

	private final MergeGroupRepository mergeGroupRepository;

	private final RoomAccess access;

	private final RoomPhaseService phaseService;

	private final RoomStateAssembler assembler;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	MergeService(ParticipantRepository participantRepository, MenuRepository menuRepository,
			MergeGroupRepository mergeGroupRepository, RoomAccess access, RoomPhaseService phaseService,
			RoomStateAssembler assembler, ApplicationEventPublisher events, Clock clock) {
		this.participantRepository = participantRepository;
		this.menuRepository = menuRepository;
		this.mergeGroupRepository = mergeGroupRepository;
		this.access = access;
		this.phaseService = phaseService;
		this.assembler = assembler;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * "이 메뉴로 하기": 내 메뉴를 다른 메뉴(targetMenuId)에 넣는다. 그 메뉴가 남고, 내 메뉴는 사라진다.
	 * 내 메뉴를 내려놓고 상대 메뉴로 하겠다는 것이라 상대에게 묻지 않고 바로 되고, 되돌릴 수 없다.
	 * 할 수 있는지는 화면의 버튼과 같은 규칙({@link MergeRules})으로 확인한다.
	 * 메뉴가 없어진 나는 합치기를 끝낸 것으로 보므로, 내가 마지막이었으면 바로 다음 단계로 넘어간다.
	 */
	@Transactional
	public RoomView mergeInto(String code, String rawToken, String targetMenuId) {
		Room room = access.lock(code);
		Participant me = access.requireParticipant(room, rawToken);
		requireMergePhase(room);

		List<Menu> menus = menuRepository.findSortedByRoom(room);
		Menu myMenu = Menu.byParticipantId(menus).get(me.getId());
		Menu target = menus.stream().filter(menu -> menu.getPublicId().equals(targetMenuId)).findFirst().orElse(null);
		MergeRules.of(participantRepository.findByRoom(room), menus).check(me, myMenu, target).ifPresent(reason -> {
			throw new BusinessException(reason);
		});

		Instant now = clock.instant();
		mergeGroupRepository.save(MergeGroup.moveInto(room, myMenu, target, now));
		phaseService.advanceIfAllDone(room, now);
		events.publishEvent(new RoomChangedEvent(code));
		return assembler.view(room, me);
	}

	/**
	 * "합치기 끝냄". 나는 더 옮길 생각이 없다는 뜻이다. 한 번 누르면 되돌릴 수 없고, 다시 눌러도 아무것도 바뀌지 않는다.
	 */
	@Transactional
	public RoomView finish(String code, String rawToken) {
		Room room = access.lock(code);
		Participant me = access.requireParticipant(room, rawToken);
		requireMergePhase(room);

		if (!me.isMergeDone()) {
			me.markMergeDone();
			phaseService.advanceIfAllDone(room, clock.instant());
			events.publishEvent(new RoomChangedEvent(code));
		}
		return assembler.view(room, me);
	}

	private void requireMergePhase(Room room) {
		if (room.getStatus() != RoomStatus.MERGING) {
			throw new BusinessException(ErrorCode.NOT_MERGE_PHASE);
		}
	}

}
