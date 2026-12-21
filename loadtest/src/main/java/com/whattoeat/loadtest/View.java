package com.whattoeat.loadtest;

import java.util.List;

import tools.jackson.databind.json.JsonMapper;

/**
 * 서버가 보내는 화면 정보(RoomView JSON)에서 부하 테스트가 쓰는 칸만 담는다. 나머지 칸은 읽지 않고 버린다.
 * 서버 코드의 RoomView, RoomState와 이름을 맞췄다.
 */
record View(Room room, Me me) {

	record Room(long version, String status, Integer pickTurn, List<Menu> voteCandidates, Result result) {
	}

	record Menu(String id, String name) {
	}

	record Result(String name, String reason) {
	}

	record Me(boolean host, String menuId, boolean menuJoined, List<String> mergeTargetIds, boolean picking,
			boolean done) {
	}

	static View parse(JsonMapper json, String body) {
		return json.readValue(body, View.class);
	}

	/**
	 * JSON을 다 읽지 않고 방 상태의 버전만 빠르게 찾는다. 찾지 못하면 -1.
	 * <p>
	 * SSE 이벤트는 행동 하나에 방 인원만큼 오므로, 받을 때마다 JSON 전체를 읽으면 부하를 보내는 쪽이 먼저 느려진다.
	 * 서버는 방 상태(room)의 칸을 code, version, status 순서로 보내서, 메뉴 이름보다 앞에 처음 나오는 version이 방의 버전이다.
	 * </p>
	 */
	static long versionOf(String body) {
		String key = "\"version\":";
		int at = body.indexOf(key);
		if (at < 0) {
			return -1;
		}
		long value = 0;
		for (int i = at + key.length(); i < body.length() && Character.isDigit(body.charAt(i)); i++) {
			value = value * 10 + (body.charAt(i) - '0');
		}
		return value;
	}

	/** 방의 진행 단계(status)를 빠르게 찾는다. 찾지 못하면 null. */
	static String statusOf(String body) {
		String key = "\"status\":\"";
		int at = body.indexOf(key);
		if (at < 0) {
			return null;
		}
		int start = at + key.length();
		return body.substring(start, body.indexOf('"', start));
	}

}
