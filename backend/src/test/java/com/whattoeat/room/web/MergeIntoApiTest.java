package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import com.whattoeat.IntegrationTest;
import com.whattoeat.room.web.RoomApiClient.MergingRoom;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * "이 메뉴로 하기": 내 메뉴를 다른 메뉴에 넣는다. 상대에게 묻지 않고 바로 되고, 넣은 메뉴(상대 메뉴)가 남는다.
 */
@IntegrationTest
class MergeIntoApiTest {

	@Autowired
	MockMvc mockMvc;

	RoomApiClient api;

	@BeforeEach
	void setUp() {
		api = new RoomApiClient(mockMvc);
	}

	@Nested
	@DisplayName("이 메뉴로 하기")
	class MergeInto {

		@Test
		@DisplayName("상대에게 묻지 않고 바로 내 메뉴가 그 메뉴에 들어가고, 그 메뉴가 남는다. 정리 기록은 모두에게 메뉴 이름으로 보인다")
		void movesRightAwayAndTargetStays() throws Exception {
			MergingRoom room = api.mergingRoom(null, "할매집 제육", "제육볶음", "김밥");
			String jeyuk = menuIdOf(room, 1);

			api.mergeInto(room.code(), room.person(0), jeyuk)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.me.menuId", nullValue()))
				.andExpect(jsonPath("$.me.mergedInto").value("제육볶음"))
				.andExpect(jsonPath("$.me.done").value(true))
				.andExpect(jsonPath("$.me.mergeTargetIds", empty()));

			String body = api.roomJson(room.code(), room.person(2));
			assertThat(JsonPath.<List<String>>read(body, "$.room.menus[*].name")).containsExactly("김밥", "제육볶음");
			assertThat(JsonPath.<String>read(body, "$.room.mergeGroups[0].kind")).isEqualTo("DIRECT");
			assertThat(JsonPath.<String>read(body, "$.room.mergeGroups[0].representative.id")).isEqualTo(jeyuk);
			assertThat(JsonPath.<String>read(body, "$.room.mergeGroups[0].representative.name")).isEqualTo("제육볶음");
			assertThat(JsonPath.<List<String>>read(body, "$.room.mergeGroups[0].menus[*].name"))
				.containsExactlyInAnyOrder("할매집 제육", "제육볶음");
			// 메뉴가 남은 사람에게는 묻는 것이 없고, 할 일(합치기 끝냄)이 그대로 남아 있다.
			api.getRoom(room.code(), room.person(1))
				.andExpect(jsonPath("$.me.menuId").value(jeyuk))
				.andExpect(jsonPath("$.me.done").value(false));
		}

		@Test
		@DisplayName("내 메뉴가 없어지므로 합치기를 끝낸 것으로 보고, 내가 마지막이었으면 바로 다음 단계로 넘어간다")
		void movingCountsAsFinishing() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String ramen = menuIdOf(room, 1);
			api.finishMerge(room.code(), room.person(1));
			api.finishMerge(room.code(), room.person(2));

			api.mergeInto(room.code(), room.person(0), ramen)
				.andExpect(jsonPath("$.room.status").value("VOTING"))
				.andExpect(jsonPath("$.room.menus[*].name", containsInAnyOrder("라면", "짜장면")));
		}

		@Test
		@DisplayName("상대가 합치기 끝냄을 눌렀어도 그 메뉴로 할 수 있다 (상대가 답할 일이 없으므로)")
		void targetMayHaveFinished() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String ramen = menuIdOf(room, 1);
			api.finishMerge(room.code(), room.person(1));

			api.mergeInto(room.code(), room.person(0), ramen).andExpect(status().isOk());
		}

		@Test
		@DisplayName("여러 사람이 같은 메뉴로 할 수 있다")
		void manyCanJoinTheSameMenu() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면", "우동");
			String ramen = menuIdOf(room, 1);

			api.mergeInto(room.code(), room.person(0), ramen).andExpect(status().isOk());
			api.mergeInto(room.code(), room.person(2), ramen).andExpect(status().isOk());

			api.getRoom(room.code(), room.person(3))
				.andExpect(jsonPath("$.room.menus[*].name", contains("라면", "우동")))
				.andExpect(jsonPath("$.me.mergeTargetIds", contains(ramen)));
		}

		@Test
		@DisplayName("이름이 같아서 하나로 정리된 메뉴로도 할 수 있다")
		void canJoinMenuMergedBySameName() throws Exception {
			MergingRoom room = api.mergingRoom(null, "제육볶음", "제육 볶음", "할매집 제육");
			String jeyuk = api.read(room.code(), room.person(2), "$.me.mergeTargetIds[0]");

			api.mergeInto(room.code(), room.person(2), jeyuk)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.room.menus.length()").value(1))
				.andExpect(jsonPath("$.me.mergedInto").value(org.hamcrest.Matchers.oneOf("제육볶음", "제육 볶음")));
		}

	}

	@Nested
	@DisplayName("할 수 없는 경우")
	class Rejections {

		@Test
		@DisplayName("메뉴를 내지 않은 사람은 할 수 없다")
		void requiresMyMenu() throws Exception {
			TestRoom created = api.createRoom(null);
			Cookie guest = api.join(created.code());
			Cookie allGood = api.join(created.code());
			api.nextPhase(created.code(), created.host(), "WAITING");
			api.propose(created.code(), created.host(), "김밥");
			api.propose(created.code(), guest, "라면");
			api.allGood(created.code(), allGood).andExpect(jsonPath("$.room.status").value("MERGING"));
			String target = api.read(created.code(), guest, "$.me.menuId");

			api.mergeInto(created.code(), allGood, target)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NO_MENU_TO_MERGE"));
			api.getRoom(created.code(), allGood).andExpect(jsonPath("$.me.mergeTargetIds", empty()));
		}

		@Test
		@DisplayName("이미 다른 메뉴로 한 사람은 또 할 수 없다 (내 메뉴가 없어졌으므로)")
		void cannotMoveTwice() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String ramen = menuIdOf(room, 1);
			String jjajang = menuIdOf(room, 2);
			api.mergeInto(room.code(), room.person(0), ramen);

			api.mergeInto(room.code(), room.person(0), jjajang)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NO_MENU_TO_MERGE"));
		}

		@Test
		@DisplayName("내 메뉴, 없는 메뉴, 다른 메뉴에 들어가 사라진 메뉴로는 할 수 없고, 메뉴를 보내지 않으면 400이다")
		void requiresAnotherRemainingMenu() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String kimbap = menuIdOf(room, 0);
			String ramen = menuIdOf(room, 1);
			api.mergeInto(room.code(), room.person(0), ramen); // 김밥은 라면에 들어가 사라진다

			api.mergeInto(room.code(), room.person(2), menuIdOf(room, 2))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CANNOT_MERGE_WITH_OWN_MENU"));
			api.mergeInto(room.code(), room.person(2), kimbap)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
			api.mergeInto(room.code(), room.person(2), "no-such-menu").andExpect(status().isNotFound());
			mockMvc.perform(post("/api/rooms/" + room.code() + "/me/merge-into").cookie(room.person(2))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("다른 메뉴가 들어와 있는 내 메뉴는 다른 메뉴로 옮길 수 없다 (들어온 사람이 고른 적 없는 메뉴로 끌려가지 않게)")
		void joinedMenuCannotMove() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String ramen = menuIdOf(room, 1);
			String jjajang = menuIdOf(room, 2);
			api.mergeInto(room.code(), room.person(0), ramen); // 김밥을 낸 사람이 라면으로 했다

			api.getRoom(room.code(), room.person(1))
				.andExpect(jsonPath("$.me.menuJoined").value(true))
				.andExpect(jsonPath("$.me.mergeTargetIds", empty()));
			api.mergeInto(room.code(), room.person(1), jjajang)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MENU_HAS_JOINERS"));
			// 들어와 있는 메뉴로 하는 것은 된다.
			api.mergeInto(room.code(), room.person(2), ramen).andExpect(status().isOk());
		}

		@Test
		@DisplayName("이름이 같아서 하나로 정리된 메뉴의 남은 쪽도 다른 메뉴로 옮길 수 없다 (같은 메뉴를 낸 사람들의 선택을 지키기 위해)")
		void sameNameRepresentativeCannotMove() throws Exception {
			MergingRoom room = api.mergingRoom(null, "제육볶음", "제육 볶음", "김밥");
			int owner = menuIdOf(room, 0) != null ? 0 : 1;
			String kimbap = menuIdOf(room, 2);

			api.getRoom(room.code(), room.person(owner))
				.andExpect(jsonPath("$.me.menuJoined").value(true))
				.andExpect(jsonPath("$.me.mergeTargetIds", empty()));
			api.mergeInto(room.code(), room.person(owner), kimbap)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MENU_HAS_JOINERS"));
		}

		@Test
		@DisplayName("합치기를 끝낸 사람은 할 수 없다")
		void finishedCannotMove() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
			String ramen = menuIdOf(room, 1);
			api.finishMerge(room.code(), room.person(0));

			api.mergeInto(room.code(), room.person(0), ramen)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MERGE_ALREADY_FINISHED"));
			api.getRoom(room.code(), room.person(0)).andExpect(jsonPath("$.me.mergeTargetIds", empty()));
		}

		@Test
		@DisplayName("합치기 단계가 아니면 할 수 없다")
		void rejectsOutsideMergePhase() throws Exception {
			MergingRoom room = api.mergingRoom(null, "김밥", "라면");
			String ramen = menuIdOf(room, 1);
			api.nextPhase(room.code(), room.host(), "MERGING").andExpect(jsonPath("$.room.status").value("VOTING"));

			api.mergeInto(room.code(), room.person(0), ramen)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NOT_MERGE_PHASE"));
		}

	}

	@Test
	@DisplayName("할 수 있는 메뉴는 남아 있는 다른 메뉴들이다 (화면의 '이 메뉴로 하기' 버튼을 켤 메뉴)")
	void targetsAreOtherRemainingMenus() throws Exception {
		MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");

		api.getRoom(room.code(), room.person(0))
			.andExpect(jsonPath("$.me.mergeTargetIds", containsInAnyOrder(menuIdOf(room, 1), menuIdOf(room, 2))));
	}

	@Test
	@DisplayName("정리 기록에는 누가 옮겼는지가 없고, 메뉴 이름만 있다")
	void recordRevealsNoOneElse() throws Exception {
		MergingRoom room = api.mergingRoom(null, "김밥", "라면", "짜장면");
		api.mergeInto(room.code(), room.person(0), menuIdOf(room, 1));

		String body = api.roomJson(room.code(), room.person(2));

		Map<String, Object> group = JsonPath.read(body, "$.room.mergeGroups[0]");
		assertThat(group).containsOnlyKeys("id", "kind", "menus", "representative");
		List<Map<String, Object>> menus = JsonPath.read(body, "$.room.mergeGroups[0].menus");
		assertThat(menus).allSatisfy(menu -> assertThat(menu).containsOnlyKeys("id", "name"));
		assertThat(JsonPath.<Map<String, Object>>read(body, "$.room.mergeGroups[0].representative"))
			.containsOnlyKeys("id", "name");
	}

	private String menuIdOf(MergingRoom room, int person) throws Exception {
		return api.read(room.code(), room.person(person), "$.me.menuId");
	}

}
