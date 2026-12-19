package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.whattoeat.IntegrationTest;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 방 상태의 버전. 화면은 HTTP 응답과 SSE 가운데 늦게 도착한 옛 상태를 이 번호로 알아보고 버린다(결정 75번).
 * 그러려면 바뀔 때마다 오르고, 바꾼 요청의 응답에도 오른 번호가 들어 있고, 바뀐 것이 없으면 그대로여야 한다.
 */
@IntegrationTest
class RoomVersionTest {

	@Autowired
	MockMvc mockMvc;

	private RoomApiClient api;

	@BeforeEach
	void setUp() {
		api = new RoomApiClient(mockMvc);
	}

	@Test
	@DisplayName("방 상태가 바뀔 때마다 버전이 오르고, 바꾼 요청의 응답에도 오른 버전이 들어 있다")
	void goesUpWithEveryChange() throws Exception {
		TestRoom room = api.createRoom(null);
		long created = versionOf(api.roomJson(room.code(), room.host()));

		Cookie guest = api.join(room.code());
		long joined = versionOf(api.roomJson(room.code(), room.host()));
		assertThat(joined).isGreaterThan(created);

		String started = api.nextPhase(room.code(), room.host(), "WAITING")
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(versionOf(started)).isGreaterThan(joined);
		assertThat(versionOf(api.roomJson(room.code(), guest))).as("응답에 담긴 버전이 바뀐 뒤의 버전이다")
			.isEqualTo(versionOf(started));

		String proposed = api.propose(room.code(), guest, "김치찌개")
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(versionOf(proposed)).isGreaterThan(versionOf(started));
	}

	@Test
	@DisplayName("거절된 요청이나 다시 들어오기(새로고침)처럼 바뀐 것이 없으면 버전은 그대로다")
	void staysWhenNothingChanges() throws Exception {
		TestRoom room = api.createRoom(null);
		Cookie guest = api.join(room.code());
		long before = versionOf(api.roomJson(room.code(), room.host()));

		api.nextPhase(room.code(), guest, "WAITING").andExpect(status().isForbidden()); // 방장이 아니다
		api.propose(room.code(), guest, "김치찌개").andExpect(status().isConflict()); // 아직 제안 단계가 아니다
		mockMvc.perform(post("/api/rooms/" + room.code() + "/participants").cookie(guest))
			.andExpect(status().isOk()); // 같은 사람이 다시 들어온다

		assertThat(versionOf(api.roomJson(room.code(), room.host()))).isEqualTo(before);
	}

	private static long versionOf(String json) {
		return JsonPath.<Number>read(json, "$.room.version").longValue();
	}

}
