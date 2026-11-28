package com.whattoeat.room.domain;

/**
 * 메뉴가 어떻게 정리됐는지.
 */
public enum MergeGroupKind {

	/** 이름이 같은 메뉴(띄어쓰기와 대소문자 무시)를 제안이 끝날 때 묻지 않고 하나로 정리했다. 남는 메뉴는 무작위로 뽑는다. */
	AUTO,

	/** 누군가 "이 메뉴로 하기"로 자기 메뉴를 다른 메뉴에 넣었다. 넣은 메뉴가 남는다. */
	DIRECT

}
