package com.whattoeat.room.application;

import java.util.List;

import com.whattoeat.room.application.RoomState.MenuScoreItem;
import com.whattoeat.room.application.RoomState.ResultItem;

/**
 * 메뉴가 정해진 방의 결과. 링크만 있으면 참여하지 않은 사람도 본다(기능 7, 결과 공유).
 * 참여자가 받는 방 상태(RoomState)에서 결과 화면에 필요한 것만 꺼낸 것이다.
 * 참여 인원, 메뉴 정리 기록, 받는 사람 본인의 정보(내 메뉴, 내 표, 방장인지)는 넣지 않는다.
 *
 * @param result 결정된 메뉴와 결정 이유
 * @param voteScores 첫 투표의 메뉴별 점수(총점이 높은 순). 투표 없이 정해졌으면 비어 있다
 * @param revoteScores 재투표의 메뉴별 점수. 재투표를 하지 않았거나, 재투표에서 아무도 표를 내지 않았으면 비어 있다
 */
public record ResultView(ResultItem result, List<MenuScoreItem> voteScores, List<MenuScoreItem> revoteScores) {

	/** 메뉴가 정해진 방의 상태에서 결과만 꺼낸다. 참여자 화면의 결과와 같은 계산을 그대로 쓴다. */
	static ResultView from(RoomState state) {
		if (state.result() == null) {
			throw new IllegalArgumentException("메뉴가 정해진 방에서만 결과를 만들 수 있다. 지금 단계: " + state.status());
		}
		return new ResultView(state.result(), state.voteScores(), state.revoteScores());
	}

}
