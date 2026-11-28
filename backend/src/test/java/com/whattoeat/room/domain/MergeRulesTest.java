package com.whattoeat.room.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import com.whattoeat.common.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * "이 메뉴로 하기"(내 메뉴를 다른 메뉴에 넣기)를 할 수 있는지에 대한 규칙. 규칙마다 거절 이유가 맞게 나오는지 확인한다.
 */
class MergeRulesTest {

	private static final Instant NOW = Instant.parse("2026-11-28T03:00:00Z");

	private final Room room = Room.create("abcdefghij", PhaseDurations.defaults(), NOW);

	private final Participant alice = participant(1);

	private final Participant bob = participant(2);

	private final Participant carol = participant(3);

	private final Menu aliceMenu = menu(11, alice);

	private final Menu bobMenu = menu(12, bob);

	private final Menu carolMenu = menu(13, carol);

	private final List<Participant> everyone = List.of(alice, bob, carol);

	private final List<Menu> menus = List.of(aliceMenu, bobMenu, carolMenu);

	@Test
	@DisplayName("남아 있는 내 메뉴를 남아 있는 다른 메뉴에 넣을 수 있다")
	void allowsRemainingMenus() {
		MergeRules rules = MergeRules.of(everyone, menus);

		assertThat(rules.check(alice, aliceMenu, bobMenu)).isEmpty();
	}

	@Test
	@DisplayName("메뉴를 내지 않았거나 내 메뉴가 이미 다른 메뉴에 들어갔으면 할 수 없다")
	void requiresMyRemainingMenu() {
		MergeRules rules = MergeRules.of(everyone, menus);
		aliceMenu.mergeInto(carolMenu);

		assertThat(rules.check(bob, null, carolMenu)).hasValue(ErrorCode.NO_MENU_TO_MERGE);
		assertThat(rules.check(alice, aliceMenu, bobMenu)).hasValue(ErrorCode.NO_MENU_TO_MERGE);
	}

	@Test
	@DisplayName("없는 메뉴, 다른 메뉴에 들어가 사라진 메뉴, 내 메뉴로는 할 수 없다")
	void requiresAnotherRemainingMenu() {
		MergeRules rules = MergeRules.of(everyone, menus);
		carolMenu.mergeInto(bobMenu);

		assertThat(rules.check(alice, aliceMenu, null)).hasValue(ErrorCode.MENU_NOT_FOUND);
		assertThat(rules.check(alice, aliceMenu, carolMenu)).hasValue(ErrorCode.MENU_NOT_FOUND);
		assertThat(rules.check(alice, aliceMenu, aliceMenu)).hasValue(ErrorCode.CANNOT_MERGE_WITH_OWN_MENU);
	}

	@Test
	@DisplayName("합치기를 끝낸 사람은 할 수 없지만, 끝낸 사람의 메뉴로는 할 수 있다 (그 사람이 답할 일이 없으므로)")
	void finishedPeopleCannotMoveButCanBeJoined() {
		bob.markMergeDone();
		MergeRules rules = MergeRules.of(everyone, menus);

		assertThat(rules.check(bob, bobMenu, aliceMenu)).hasValue(ErrorCode.MERGE_ALREADY_FINISHED);
		assertThat(rules.check(alice, aliceMenu, bobMenu)).isEmpty();
	}

	@Test
	@DisplayName("다른 메뉴가 들어와 있는 메뉴는 다른 메뉴로 옮길 수 없다 (들어온 사람이 고른 적 없는 메뉴로 끌려가지 않게)")
	void joinedMenuCannotMove() {
		aliceMenu.mergeInto(bobMenu);
		MergeRules rules = MergeRules.of(everyone, menus);

		assertThat(rules.isJoined(bobMenu)).isTrue();
		assertThat(rules.check(bob, bobMenu, carolMenu)).hasValue(ErrorCode.MENU_HAS_JOINERS);
		assertThat(rules.targets(bob, bobMenu, menus)).isEmpty();
		assertThat(rules.check(carol, carolMenu, bobMenu)).as("들어와 있는 메뉴로 하는 것은 된다").isEmpty();
	}

	@Test
	@DisplayName("할 수 있는 메뉴만 골라 준다 (화면의 '이 메뉴로 하기' 버튼을 켤 메뉴)")
	void listsTargets() {
		Participant dave = participant(4);
		Menu daveMenu = menu(14, dave);
		carolMenu.mergeInto(bobMenu);
		MergeRules rules = MergeRules.of(List.of(alice, bob, carol, dave),
				List.of(aliceMenu, bobMenu, carolMenu, daveMenu));

		assertThat(rules.targets(alice, aliceMenu, List.of(aliceMenu, bobMenu, carolMenu, daveMenu)))
			.as("내 메뉴와 사라진 메뉴는 빠진다")
			.containsExactly(bobMenu, daveMenu);
		assertThat(rules.targets(carol, carolMenu, List.of(aliceMenu, bobMenu, carolMenu, daveMenu)))
			.as("이미 다른 메뉴로 한 사람은 할 수 있는 곳이 없다")
			.isEmpty();
	}

	private Participant participant(long id) {
		Participant participant = Participant.guest(room, "token-hash-" + id, NOW);
		ReflectionTestUtils.setField(participant, "id", id);
		return participant;
	}

	private Menu menu(long id, Participant owner) {
		Menu menu = Menu.propose(room, owner, new MenuName("메뉴" + id), NOW);
		ReflectionTestUtils.setField(menu, "id", id);
		return menu;
	}

}
