package com.whattoeat.room.domain;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.whattoeat.common.error.ErrorCode;

/**
 * "이 메뉴로 하기"(내 메뉴를 다른 메뉴에 넣기)를 할 수 있는지 판단하는 규칙.
 * API의 검사와 화면의 "이 메뉴로 하기" 버튼이 이 규칙 하나를 같이 쓴다.
 * 그래서 화면에서 켜진 버튼을 눌렀는데 서버가 거절하는 식으로 둘이 어긋나지 않는다.
 * 방의 참여자와 메뉴를 한 번 읽어서 만들고, 그 뒤로는 DB를 읽지 않는다.
 */
public final class MergeRules {

	/** "합치기 끝냄"을 누른 참여자 */
	private final Set<Long> finishedParticipantIds;

	/**
	 * 다른 메뉴가 들어와 있는 메뉴. 다른 메뉴로 옮길 수 없다.
	 * A가 B 메뉴로 했는데 B가 C 메뉴로 옮겨 버리면, A는 고른 적 없는 C로 끌려가기 때문이다.
	 * 이름이 같아서 하나로 정리된 메뉴의 남은 쪽도 마찬가지다(같은 메뉴를 낸 사람들의 선택을 지킨다).
	 */
	private final Set<Long> joinedMenuIds;

	private MergeRules(Set<Long> finishedParticipantIds, Set<Long> joinedMenuIds) {
		this.finishedParticipantIds = finishedParticipantIds;
		this.joinedMenuIds = joinedMenuIds;
	}

	public static MergeRules of(List<Participant> participants, List<Menu> menus) {
		Set<Long> finished = participants.stream()
			.filter(Participant::isMergeDone)
			.map(Participant::getId)
			.collect(Collectors.toSet());
		Set<Long> joined = menus.stream()
			.filter(Menu::isMerged)
			.map(menu -> menu.getMergedInto().getId())
			.collect(Collectors.toSet());
		return new MergeRules(finished, joined);
	}

	/**
	 * me가 자기 메뉴(myMenu)를 target에 넣을 수 있는지. 상대에게 묻지 않으므로, 상대가 합치기를 끝냈어도 된다.
	 *
	 * @param myMenu me가 낸 메뉴. 내지 않았으면 null
	 * @param target 넣을 메뉴. 이 방에 없으면 null
	 * @return 할 수 없는 이유. 할 수 있으면 비어 있다
	 */
	public Optional<ErrorCode> check(Participant me, Menu myMenu, Menu target) {
		if (myMenu == null || myMenu.isMerged()) {
			return Optional.of(ErrorCode.NO_MENU_TO_MERGE);
		}
		if (finishedParticipantIds.contains(me.getId())) {
			return Optional.of(ErrorCode.MERGE_ALREADY_FINISHED);
		}
		if (isJoined(myMenu)) {
			return Optional.of(ErrorCode.MENU_HAS_JOINERS);
		}
		if (target == null || target.isMerged()) {
			return Optional.of(ErrorCode.MENU_NOT_FOUND);
		}
		if (target.getId().equals(myMenu.getId())) {
			return Optional.of(ErrorCode.CANNOT_MERGE_WITH_OWN_MENU);
		}
		return Optional.empty();
	}

	/** menus 중에서 me가 지금 자기 메뉴를 넣을 수 있는 메뉴들. 화면의 "이 메뉴로 하기" 버튼을 켤 메뉴다. */
	public List<Menu> targets(Participant me, Menu myMenu, List<Menu> menus) {
		return menus.stream().filter(target -> check(me, myMenu, target).isEmpty()).toList();
	}

	/** 이 메뉴에 다른 메뉴가 들어와 있는지. 그러면 이 메뉴는 다른 메뉴로 옮길 수 없다. */
	public boolean isJoined(Menu menu) {
		return menu != null && joinedMenuIds.contains(menu.getId());
	}

}
