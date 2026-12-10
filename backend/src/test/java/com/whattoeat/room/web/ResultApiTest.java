package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import com.whattoeat.IntegrationTest;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import com.whattoeat.room.web.RoomApiClient.VotingRoom;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 결과 공유(기능 7): 메뉴가 정해진 방의 결과는 링크만 있으면 참여하지 않은 사람도 본다.
 * 정해지기 전에는 아무것도 보여주지 않는다. 진행 중인 방의 메뉴와 정리 현황은 참여자만 봐야 하기 때문이다.
 */
@IntegrationTest
class ResultApiTest {

	@Autowired
	MockMvc mockMvc;

	RoomApiClient api;

	@BeforeEach
	void setUp() {
		api = new RoomApiClient(mockMvc);
	}

	@Test
	@DisplayName("메뉴가 정해진 방은 쿠키 없이도 결정된 메뉴, 결정 이유, 메뉴별 점수를 볼 수 있다")
	void showsResultWithoutCookie() throws Exception {
		VotingRoom room = api.votingRoom(null, "김밥", "라면", "짜장면");
		String kimbap = menuId(room, "김밥");
		api.vote(room.code(), room.person(0), Map.of(kimbap, 1));
		api.vote(room.code(), room.person(1), Map.of(kimbap, 1, menuId(room, "라면"), -1));
		api.voteAllGood(room.code(), room.person(2)).andExpect(jsonPath("$.room.status").value("FINISHED"));

		result(room.code()).andExpect(status().isOk())
			.andExpect(jsonPath("$.result.name").value("김밥"))
			.andExpect(jsonPath("$.result.reason").value("VOTE"))
			.andExpect(jsonPath("$.voteScores[*].menu.name", contains("김밥", "짜장면", "라면")))
			.andExpect(jsonPath("$.voteScores[*].plus", contains(2, 0, 0)))
			.andExpect(jsonPath("$.voteScores[*].minus", contains(0, 0, 1)))
			.andExpect(jsonPath("$.voteScores[*].total", contains(2, 0, -1)))
			.andExpect(jsonPath("$.revoteScores", empty()));
	}

	@Test
	@DisplayName("참여자 화면과 같은 결과를 보여준다")
	void matchesParticipantView() throws Exception {
		VotingRoom room = api.votingRoom(null, "김밥", "라면");
		api.vote(room.code(), room.person(0), Map.of(menuId(room, "라면"), 1));
		api.voteAllGood(room.code(), room.person(1)).andExpect(jsonPath("$.room.status").value("FINISHED"));

		String participantView = api.roomJson(room.code(), room.host());
		String resultView = resultJson(room.code());
		for (String field : new String[] { "result", "voteScores", "revoteScores" }) {
			Object seenByParticipant = JsonPath.read(participantView, "$.room." + field);
			Object seenByAnyone = JsonPath.read(resultView, "$." + field);
			assertThat(seenByAnyone).as(field).isEqualTo(seenByParticipant);
		}
	}

	@Test
	@DisplayName("재투표로 정해진 방은 첫 투표와 재투표 점수가 모두 보인다")
	void showsBothRoundsAfterRevote() throws Exception {
		VotingRoom room = tiedRoom();
		String kimbap = menuId(room, "김밥");
		api.vote(room.code(), room.person(0), Map.of(kimbap, 1));
		api.vote(room.code(), room.person(1), Map.of(kimbap, 1));
		api.voteAllGood(room.code(), room.person(2)).andExpect(jsonPath("$.room.status").value("FINISHED"));

		result(room.code()).andExpect(status().isOk())
			.andExpect(jsonPath("$.result.name").value("김밥"))
			.andExpect(jsonPath("$.result.reason").value("REVOTE"))
			.andExpect(jsonPath("$.voteScores", hasSize(3)))
			.andExpect(jsonPath("$.revoteScores[*].menu.name", contains("김밥", "라면")))
			.andExpect(jsonPath("$.revoteScores[*].total", contains(2, 0)));
	}

	@Test
	@DisplayName("투표 없이 정해진 방(메뉴가 하나뿐, 뽑힌 사람이 정함)은 점수 없이 결정된 메뉴와 이유만 보인다")
	void showsResultWithoutScoresWhenNoVote() throws Exception {
		TestRoom onlyMenu = api.createRoom(null);
		api.nextPhase(onlyMenu.code(), onlyMenu.host(), "WAITING").andExpect(status().isOk());
		// 혼자 메뉴를 내면 바로 끝나고, 메뉴가 하나라 투표 없이 정해진다.
		api.propose(onlyMenu.code(), onlyMenu.host(), "김밥").andExpect(jsonPath("$.room.status").value("FINISHED"));

		result(onlyMenu.code()).andExpect(status().isOk())
			.andExpect(jsonPath("$.result.name").value("김밥"))
			.andExpect(jsonPath("$.result.reason").value("ONLY_MENU"))
			.andExpect(jsonPath("$.voteScores", empty()))
			.andExpect(jsonPath("$.revoteScores", empty()));

		VotingRoom picked = api.randomPickRoom(null, 2);
		api.decidePick(picked.code(), api.picker(picked.code(), picked.people()), "떡볶이")
			.andExpect(jsonPath("$.room.status").value("FINISHED"));

		result(picked.code()).andExpect(status().isOk())
			.andExpect(jsonPath("$.result.name").value("떡볶이"))
			.andExpect(jsonPath("$.result.reason").value("PICKED"))
			.andExpect(jsonPath("$.voteScores", empty()))
			.andExpect(jsonPath("$.revoteScores", empty()));
	}

	@Test
	@DisplayName("메뉴가 정해지기 전에는 어느 단계에서든 409로 거절한다")
	void rejectsBeforeDecision() throws Exception {
		TestRoom room = api.createRoom(null);
		Cookie second = api.join(room.code());
		Cookie third = api.join(room.code());
		expectNotReady(room.code(), room.host(), "WAITING");

		api.nextPhase(room.code(), room.host(), "WAITING").andExpect(status().isOk());
		expectNotReady(room.code(), room.host(), "PROPOSING");

		api.propose(room.code(), room.host(), "김밥");
		api.propose(room.code(), second, "라면");
		api.propose(room.code(), third, "짜장면");
		expectNotReady(room.code(), room.host(), "MERGING");

		for (Cookie person : new Cookie[] { room.host(), second, third }) {
			api.finishMerge(room.code(), person).andExpect(status().isOk());
		}
		expectNotReady(room.code(), room.host(), "VOTING");

		api.vote(room.code(), room.host(), Map.of(api.menuIdNamed(room.code(), room.host(), "김밥"), 1));
		api.vote(room.code(), second, Map.of(api.menuIdNamed(room.code(), room.host(), "라면"), 1));
		api.voteAllGood(room.code(), third);
		expectNotReady(room.code(), room.host(), "REVOTING");

		VotingRoom pickRoom = api.randomPickRoom(null, 2);
		expectNotReady(pickRoom.code(), pickRoom.host(), "RANDOM_PICK");
	}

	@Test
	@DisplayName("결과에는 결정된 메뉴와 점수만 있다. 참여자 쿠키를 보내도 내 메뉴, 내 표, 방장인지, 참여 인원은 없다")
	void containsNoPersonalInfo() throws Exception {
		VotingRoom room = api.votingRoom(null, "김밥", "라면");
		api.vote(room.code(), room.host(), Map.of(menuId(room, "김밥"), 1));
		api.voteAllGood(room.code(), room.person(1)).andExpect(jsonPath("$.room.status").value("FINISHED"));

		String json = mockMvc.perform(get(resultPath(room.code())).cookie(room.host()))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		Map<String, Object> body = JsonPath.read(json, "$");
		assertThat(body).containsOnlyKeys("result", "voteScores", "revoteScores");
		Map<String, Object> result = JsonPath.read(json, "$.result");
		assertThat(result).containsOnlyKeys("name", "reason");
		Map<String, Object> score = JsonPath.read(json, "$.voteScores[0]");
		assertThat(score).containsOnlyKeys("menu", "plus", "minus", "total");
	}

	@Test
	@DisplayName("결과를 보는 것은 참여가 아니다. 쿠키를 주지 않고, 참여 인원도 늘지 않는다")
	void viewingIsNotJoining() throws Exception {
		VotingRoom room = api.votingRoom(null, "김밥", "라면");
		api.voteAllGood(room.code(), room.person(0));
		api.vote(room.code(), room.person(1), Map.of(menuId(room, "라면"), 1))
			.andExpect(jsonPath("$.room.status").value("FINISHED"));

		result(room.code()).andExpect(status().isOk()).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
		result(room.code()).andExpect(status().isOk());

		api.getRoom(room.code(), room.host()).andExpect(jsonPath("$.room.participantCount").value(2));
	}

	@Test
	@DisplayName("없는 방이면 404다")
	void unknownRoom() throws Exception {
		result("NoSuchRoom").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
	}

	private ResultActions result(String code) throws Exception {
		return mockMvc.perform(get(resultPath(code)));
	}

	private String resultJson(String code) throws Exception {
		return result(code).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private static String resultPath(String code) {
		return "/api/rooms/" + code + "/result";
	}

	/** 방이 expectedStatus 단계인지 참여자 화면으로 먼저 확인하고, 그 단계에서 결과를 보면 409인지 본다. */
	private void expectNotReady(String code, Cookie participant, String expectedStatus) throws Exception {
		api.getRoom(code, participant).andExpect(jsonPath("$.room.status").value(expectedStatus));
		result(code).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESULT_NOT_READY"));
	}

	/** 첫 투표가 김밥과 라면의 동점이라 재투표 중인 방. 짜장면은 0점이다. */
	private VotingRoom tiedRoom() throws Exception {
		VotingRoom room = api.votingRoom(null, "김밥", "라면", "짜장면");
		api.vote(room.code(), room.person(0), Map.of(menuId(room, "김밥"), 1));
		api.vote(room.code(), room.person(1), Map.of(menuId(room, "라면"), 1));
		api.voteAllGood(room.code(), room.person(2)).andExpect(jsonPath("$.room.status").value("REVOTING"));
		return room;
	}

	private String menuId(VotingRoom room, String name) throws Exception {
		return api.menuIdNamed(room.code(), room.host(), name);
	}

}
