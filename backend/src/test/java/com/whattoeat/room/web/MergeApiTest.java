package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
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
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class MergeApiTest {

	@Autowired
	MockMvc mockMvc;

	RoomApiClient api;

	@BeforeEach
	void setUp() {
		api = new RoomApiClient(mockMvc);
	}

	@Nested
	@DisplayName("합치기 단계 열기")
	class Open {

		@Test
		@DisplayName("제안이 끝났을 때 메뉴가 2개 이상이면 합치기 단계가 되고, 방장이 정한 합치기 시간 뒤에 끝난다")
		void opensWithMergeTimer() throws Exception {
			MergingRoom room = mergingRoomWith("{\"mergeSeconds\": 90}", "김밥", "라면");

			String body = api.roomJson(room.code(), room.host());

			Instant endsAt = Instant.parse(JsonPath.read(body, "$.room.phaseEndsAt"));
			Instant serverTime = Instant.parse(JsonPath.read(body, "$.room.serverTime"));
			assertThat(Duration.between(serverTime, endsAt)).isBetween(Duration.ofSeconds(89), Duration.ofSeconds(90));
		}

		@Test
		@DisplayName("이름이 같은 메뉴가 없어도 합치기 단계는 열린다 (다른 메뉴로 옮기는 건 이름과 상관없이 할 수 있으므로)")
		void opensEvenWithoutGroups() throws Exception {
			MergingRoom room = mergingRoom("김밥", "라면");

			api.getRoom(room.code(), room.host())
				.andExpect(jsonPath("$.room.status").value("MERGING"))
				.andExpect(jsonPath("$.room.mergeGroups", empty()))
				.andExpect(jsonPath("$.room.doneCount").value(0))
				.andExpect(jsonPath("$.me.done").value(false));
		}

		@Test
		@DisplayName("띄어쓰기와 대소문자만 다른 메뉴는 묻지 않고 바로 하나로 정리되고, 그중 하나만 남는다")
		void mergesSameNamesWithoutAsking() throws Exception {
			MergingRoom room = mergingRoom("제육 볶음", "김밥", "제육볶음", "Pizza", "pizza");

			String body = api.roomJson(room.code(), room.person(1));
			assertThat(JsonPath.<List<String>>read(body, "$.room.mergeGroups[*].kind")).containsExactly("AUTO", "AUTO");
			List<String> menus = JsonPath.read(body, "$.room.menus[*].name");
			assertThat(menus).hasSize(3)
				.contains("김밥")
				.containsAnyOf("제육 볶음", "제육볶음")
				.containsAnyOf("Pizza", "pizza");
			// 정리 기록의 "남은 메뉴"가 메뉴 목록에 남아 있는 바로 그 메뉴다.
			assertThat(JsonPath.<List<String>>read(body, "$.room.mergeGroups[*].representative.id"))
				.isSubsetOf(JsonPath.<List<String>>read(body, "$.room.menus[*].id"));

			// 같은 이름을 낸 두 사람 중 한 사람은 메뉴가 남고, 다른 사람은 남은 메뉴로 정리되어 할 일이 없다.
			List<String> jeyukOwners = List.of(api.roomJson(room.code(), room.person(0)),
					api.roomJson(room.code(), room.person(2)));
			assertThat(jeyukOwners).filteredOn(me -> JsonPath.read(me, "$.me.menuId") != null).hasSize(1);
			assertThat(jeyukOwners).filteredOn(me -> JsonPath.read(me, "$.me.menuId") == null)
				.singleElement()
				.satisfies(me -> {
					assertThat(JsonPath.<String>read(me, "$.me.mergedInto")).isIn("제육 볶음", "제육볶음");
					assertThat(JsonPath.<Boolean>read(me, "$.me.done")).isTrue();
				});
			assertThat(JsonPath.<Integer>read(body, "$.room.doneCount")).as("정리되어 메뉴가 없는 두 사람").isEqualTo(2);
		}

		@Test
		@DisplayName("이름이 같은 메뉴를 정리하고 1개만 남으면 합치기 단계 없이 바로 그 메뉴로 결정된다")
		void decidesRightAwayWhenOneMenuRemains() throws Exception {
			TestRoom created = api.createRoom(null);
			Cookie guest = api.join(created.code());
			api.nextPhase(created.code(), created.host(), "WAITING");
			api.propose(created.code(), created.host(), "김밥");

			String body = api.propose(created.code(), guest, "김 밥")
				.andExpect(jsonPath("$.room.status").value("FINISHED"))
				.andExpect(jsonPath("$.room.result.reason").value("ONLY_MENU"))
				.andReturn()
				.getResponse()
				.getContentAsString();
			assertThat(JsonPath.<String>read(body, "$.room.result.name")).isIn("김밥", "김 밥");
		}

	}

	@Nested
	@DisplayName("합치기 끝냄")
	class Finish {

		@Test
		@DisplayName("메뉴가 남은 사람은 합치기 끝냄을 눌러야 끝낸 것이고, 모두 끝내면 시간이 남아 있어도 바로 투표 단계로 간다")
		void movesToVotingWhenEveryoneFinishes() throws Exception {
			MergingRoom room = mergingRoom("김밥", "라면");

			api.finishMerge(room.code(), room.person(0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.me.done").value(true))
				.andExpect(jsonPath("$.room.doneCount").value(1))
				.andExpect(jsonPath("$.room.status").value("MERGING"));
			api.finishMerge(room.code(), room.person(1))
				.andExpect(jsonPath("$.room.status").value("VOTING"))
				.andExpect(jsonPath("$.room.phaseEndsAt", notNullValue()))
				.andExpect(jsonPath("$.room.menus[*].name", containsInAnyOrder("김밥", "라면")));
		}

		@Test
		@DisplayName("합치기 끝냄을 두 번 눌러도 그대로다")
		void finishingTwiceChangesNothing() throws Exception {
			MergingRoom room = mergingRoom("김밥", "라면", "짜장면");
			api.finishMerge(room.code(), room.person(0)).andExpect(jsonPath("$.room.doneCount").value(1));

			api.finishMerge(room.code(), room.person(0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.room.doneCount").value(1));
		}

		@Test
		@DisplayName("메뉴를 내지 않은 사람과 메뉴가 정리되어 없는 사람은 누르지 않아도 끝낸 것으로 센다")
		void peopleWithoutMenuAreDone() throws Exception {
			TestRoom created = api.createRoom(null);
			Cookie host = created.host();
			Cookie guest = api.join(created.code());
			Cookie kimbap = api.join(created.code());
			Cookie allGood = api.join(created.code());
			api.nextPhase(created.code(), host, "WAITING");
			api.propose(created.code(), host, "제육볶음");
			api.propose(created.code(), guest, "제육 볶음");
			api.propose(created.code(), kimbap, "김밥");
			// 모두 끝내서 합치기 단계가 되면, 이름이 같은 두 메뉴는 하나로 정리된다.
			api.allGood(created.code(), allGood)
				.andExpect(jsonPath("$.room.status").value("MERGING"))
				.andExpect(jsonPath("$.room.doneCount").value(2))
				.andExpect(jsonPath("$.me.done").value(true));

			// 메뉴가 남은 사람(남은 제육 메뉴를 낸 사람, 김밥)만 누르면 모두 끝난다.
			Cookie jeyukOwner = JsonPath.read(api.roomJson(created.code(), host), "$.me.menuId") != null ? host : guest;
			api.finishMerge(created.code(), jeyukOwner).andExpect(jsonPath("$.room.status").value("MERGING"));
			api.finishMerge(created.code(), kimbap).andExpect(jsonPath("$.room.status").value("VOTING"));
		}

		@Test
		@DisplayName("합치기 단계에 늦게 들어온 사람은 낼 메뉴가 없어서 끝낸 사람으로 센다")
		void lateJoinerIsDone() throws Exception {
			MergingRoom room = mergingRoom("김밥", "라면");

			api.getRoom(room.code(), api.join(room.code()))
				.andExpect(jsonPath("$.me.done").value(true))
				.andExpect(jsonPath("$.room.participantCount").value(3))
				.andExpect(jsonPath("$.room.doneCount").value(1));
			api.finishMerge(room.code(), room.person(0));
			api.finishMerge(room.code(), room.person(1)).andExpect(jsonPath("$.room.status").value("VOTING"));
		}

	}

	@Nested
	@DisplayName("단계 넘어가기")
	class NextPhase {

		@Test
		@DisplayName("합치기 단계가 아니면 합치기 끝냄을 누를 수 없다")
		void rejectsOutsideMergePhase() throws Exception {
			TestRoom proposing = api.createRoom(null);
			api.nextPhase(proposing.code(), proposing.host(), "WAITING");
			api.finishMerge(proposing.code(), proposing.host())
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NOT_MERGE_PHASE"));

			MergingRoom room = mergingRoom("김밥", "라면");
			api.nextPhase(room.code(), room.host(), "MERGING").andExpect(jsonPath("$.room.status").value("VOTING"));
			api.finishMerge(room.code(), room.person(1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NOT_MERGE_PHASE"));
		}

	}

	@Test
	@DisplayName("합치기 그룹에는 누가 어떤 메뉴를 냈는지가 없다")
	void groupRevealsNoOwners() throws Exception {
		MergingRoom room = mergingRoom("제육볶음", "제육 볶음", "김밥");

		String body = api.roomJson(room.code(), room.person(2));

		Map<String, Object> group = JsonPath.read(body, "$.room.mergeGroups[0]");
		assertThat(group).containsOnlyKeys("id", "kind", "menus", "representative");
		List<Map<String, Object>> menus = JsonPath.read(body, "$.room.mergeGroups[0].menus");
		assertThat(menus).allSatisfy(menu -> assertThat(menu).containsOnlyKeys("id", "name"));
		assertThat(JsonPath.<Map<String, Object>>read(body, "$.room.mergeGroups[0].representative"))
			.containsOnlyKeys("id", "name");
	}

	/** 각자 메뉴를 하나씩 내서 합치기 단계가 된 방. menus[i]를 낸 사람이 person(i)이고, 첫 번째가 방장이다. */
	private MergingRoom mergingRoom(String... menus) throws Exception {
		return api.mergingRoom(null, menus);
	}

	private MergingRoom mergingRoomWith(String createBody, String... menus) throws Exception {
		return api.mergingRoom(createBody, menus);
	}

}
