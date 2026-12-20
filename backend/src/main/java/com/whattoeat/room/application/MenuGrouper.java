package com.whattoeat.room.application;

import java.util.List;

/**
 * 같은 메뉴로 보이는 이름끼리 묶는 부품. 합치기 단계가 열릴 때 이 결과로 자동 그룹을 만든다.
 * 구현은 이름이 같은 메뉴만 묶는 {@link SameNameMenuGrouper} 하나다. 원래 기능 6에서 AI로 바꿔 끼우려고 따로 뒀지만,
 * AI는 묶지 않고 표시만 하기로 했고(결정 61번) 기능 6도 보류했다(결정 78번).
 */
public interface MenuGrouper {

	/**
	 * @param names 메뉴 이름들
	 * @return 묶음마다 names 안의 위치(0부터) 목록. 2개 이상인 묶음만 돌려주고, 한 위치는 많아야 한 묶음에 들어간다
	 */
	List<List<Integer>> group(List<String> names);

}
