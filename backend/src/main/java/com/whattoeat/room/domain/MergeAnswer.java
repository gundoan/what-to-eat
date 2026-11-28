package com.whattoeat.room.domain;

/**
 * 예전에 "합칠까요?"라고 물을 때 한 사람의 답. 지금은 묻지 않고 정리하므로 AGREED만 쓴다.
 * 다른 값은 DB에 남은 예전 기록을 읽을 수 있게 남겨 둔다(docs/decisions.md 60번).
 */
public enum MergeAnswer {

	/** 아직 답하지 않았다(예전 기록) */
	WAITING,

	/** 합치기. 지금은 정리된 메뉴가 모두 이 값이다 */
	AGREED,

	/** 합치지 않기(예전 기록) */
	DECLINED

}
