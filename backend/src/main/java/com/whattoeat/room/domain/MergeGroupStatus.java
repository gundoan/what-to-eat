package com.whattoeat.room.domain;

/**
 * 정리 기록의 상태. 지금은 만들 때 바로 정리하므로 늘 MERGED다.
 * 다른 값은 예전에 "합칠까요?"라고 묻던 때의 기록을 읽을 수 있게 남겨 둔다(docs/decisions.md 60번).
 */
public enum MergeGroupStatus {

	/** 답을 기다리는 중(예전 기록) */
	PENDING,

	/** 하나로 정리됐다 */
	MERGED,

	/** 합치지 않았다(예전 기록) */
	NOT_MERGED

}
