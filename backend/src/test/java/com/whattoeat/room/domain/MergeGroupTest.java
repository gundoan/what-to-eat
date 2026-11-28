package com.whattoeat.room.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MergeGroupTest {

	private static final Instant NOW = Instant.parse("2026-11-28T03:00:00Z");

	private static final Room ROOM = Room.create("abcdefghij", PhaseDurations.defaults(), NOW);

	@Test
	@DisplayName("정리하려면 서로 다른 메뉴가 2개 이상 있어야 한다")
	void needsAtLeastTwoDifferentMenus() {
		Menu a = menu(1, "제육볶음");

		assertThatThrownBy(() -> MergeGroup.sameMenus(ROOM, List.of(a), new SecureRandom(), NOW))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> MergeGroup.sameMenus(ROOM, List.of(a, a), new SecureRandom(), NOW))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> MergeGroup.moveInto(ROOM, a, a, NOW)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("이름이 같은 메뉴들은 묻지 않고 바로 하나로 정리되고, 뽑힌 하나만 남는다")
	void sameMenusAreMergedRightAway() {
		Menu a = menu(1, "제육볶음");
		Menu b = menu(2, "제육 볶음");
		Menu c = menu(3, "제육볶음");

		MergeGroup group = MergeGroup.sameMenus(ROOM, List.of(a, b, c), alwaysPick(1), NOW);

		assertThat(group.getStatus()).isEqualTo(MergeGroupStatus.MERGED);
		assertThat(group.getKind()).isEqualTo(MergeGroupKind.AUTO);
		assertThat(group.getRepresentative()).isSameAs(b);
		assertThat(group.getTarget()).isNull();
		assertThat(group.getMenus()).containsExactly(a, b, c);
		assertThat(b.isMerged()).isFalse();
		assertThat(a.getMergedInto()).isSameAs(b);
		assertThat(c.getMergedInto()).isSameAs(b);
	}

	@Test
	@DisplayName("여러 번 정리하면 이름이 같은 메뉴가 모두 한 번 이상 남는다 (남는 메뉴는 무작위로 뽑는다)")
	void remainingMenuIsRandom() {
		RandomGenerator random = new SecureRandom();
		Set<String> chosenNames = new HashSet<>();
		for (int trial = 0; trial < 200; trial++) {
			MergeGroup group = MergeGroup.sameMenus(ROOM, List.of(menu(1, "제육볶음"), menu(2, "제육 볶음")), random,
					NOW);
			chosenNames.add(group.getRepresentative().getName());
		}
		// 둘 중 하나가 200번 내내 안 뽑힐 확률은 2 × (1/2)^200 이라 사실상 0이다.
		assertThat(chosenNames).containsExactlyInAnyOrder("제육볶음", "제육 볶음");
	}

	@Test
	@DisplayName("'이 메뉴로 하기'는 묻지 않고 바로 정리되고, 넣은 메뉴(상대 메뉴)가 남는다")
	void moveIntoMergesRightAwayAndKeepsTarget() {
		Menu mover = menu(1, "할매집 제육");
		Menu target = menu(2, "제육볶음");

		MergeGroup move = MergeGroup.moveInto(ROOM, mover, target, NOW);

		assertThat(move.getKind()).isEqualTo(MergeGroupKind.DIRECT);
		assertThat(move.getStatus()).isEqualTo(MergeGroupStatus.MERGED);
		assertThat(move.getTarget()).isSameAs(target);
		assertThat(move.getRepresentative()).isSameAs(target);
		assertThat(mover.getMergedInto()).isSameAs(target);
		assertThat(target.isMerged()).isFalse();
	}

	private static Menu menu(long id, String name) {
		Participant owner = Participant.guest(ROOM, "token-hash-" + id, NOW);
		Menu menu = Menu.propose(ROOM, owner, new MenuName(name), NOW);
		// DB 없이 테스트하므로, DB가 붙여 주는 번호를 직접 넣는다.
		ReflectionTestUtils.setField(menu, "id", id);
		return menu;
	}

	/** 항상 index번째를 고르는 난수. 무작위인 부분을 정해 놓고 확인할 때 쓴다. */
	private static RandomGenerator alwaysPick(int index) {
		return new RandomGenerator() {

			@Override
			public long nextLong() {
				return index;
			}

			@Override
			public int nextInt(int bound) {
				return index;
			}

		};
	}

}
