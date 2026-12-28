package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.whattoeat.IntegrationTest;
import com.whattoeat.room.application.RoomCleanupService;
import com.whattoeat.room.domain.PhaseDurations;
import com.whattoeat.room.domain.RoomRepository;
import com.whattoeat.room.web.RoomApiClient.MergingRoom;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import com.whattoeat.room.web.RoomApiClient.VotingRoom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 오래된 방 정리(기능 8): 만든 지 7일이 지난 방은 끝났든 아니든, 방에 딸린 기록까지 모두 지운다.
 * 지우기 전에 방마다 숫자 요약을 사용 통계(room_stat)에 남긴다(결정 86번).
 *
 * <p>
 * 사람들이 쓰는 것처럼 API로 방을 진행해서 모든 테이블에 행을 만든 뒤, 만든 시각만 SQL로 앞당겨서 지운다.
 * 다른 통합 테스트와 같은 DB를 쓰므로, 지울 방은 만든 시각을 8일 이상 앞당겨서 방금 만든 다른 테스트의 방과 섞이지 않게 한다.
 */
@IntegrationTest
class RoomCleanupTest {

	/**
	 * 테이블마다, 방들(:rooms)에 딸린 행의 번호를 찾는 SQL. 지우기 전에 행 번호를 모아 두고, 지운 뒤 그 행이 모두 없어졌는지 본다.
	 * 테이블을 새로 만들면 RoomCleanupService와 여기에 더해야 한다. 잊으면 onlyKnownTablesExist가 실패해서 알려준다.
	 */
	private static final Map<String, String> ROWS_OF_ROOMS = new LinkedHashMap<>();

	static {
		ROWS_OF_ROOMS.put("room", "SELECT id FROM room WHERE id IN (:rooms)");
		ROWS_OF_ROOMS.put("participant", "SELECT id FROM participant WHERE room_id IN (:rooms)");
		ROWS_OF_ROOMS.put("menu", "SELECT id FROM menu WHERE room_id IN (:rooms)");
		ROWS_OF_ROOMS.put("merge_group", "SELECT id FROM merge_group WHERE room_id IN (:rooms)");
		ROWS_OF_ROOMS.put("merge_group_member", """
				SELECT m.id FROM merge_group_member m JOIN merge_group g ON g.id = m.merge_group_id
				WHERE g.room_id IN (:rooms)
				""");
		ROWS_OF_ROOMS.put("ballot", "SELECT id FROM ballot WHERE room_id IN (:rooms)");
		ROWS_OF_ROOMS.put("vote", """
				SELECT v.id FROM vote v JOIN ballot b ON b.id = v.ballot_id
				WHERE b.room_id IN (:rooms)
				""");
		ROWS_OF_ROOMS.put("pick_turn", "SELECT id FROM pick_turn WHERE room_id IN (:rooms)");
	}

	@Autowired
	MockMvc mockMvc;

	@Autowired
	RoomCleanupService cleanupService;

	@Autowired
	RoomRepository roomRepository;

	@Autowired
	NamedParameterJdbcTemplate jdbc;

	@Autowired
	Clock clock;

	RoomApiClient api;

	@BeforeEach
	void setUp() {
		api = new RoomApiClient(mockMvc);
	}

	@Test
	@DisplayName("만든 지 7일이 지난 방은 끝났든 아니든, 참여자·메뉴·정리 기록·투표지와 표·뽑기 차례까지 모두 지운다")
	void deletesOldRoomsWithEverythingInThem() throws Exception {
		List<String> codes = List.of(finishedByRevoteAfterMerging(), finishedByPick(), pickingRoom(),
				api.createRoom(null).code() /* 대기 중 */);
		List<Long> roomIds = roomIds(codes);
		Map<String, List<Long>> rows = rowsOf(roomIds);
		assertThat(rows).as("모든 테이블에 지울 행이 있어야, 모든 테이블을 지우는지 확인할 수 있다")
			.allSatisfy((table, ids) -> assertThat(ids).as(table).isNotEmpty());
		assertThat(count("SELECT count(*) FROM room WHERE id IN (:rooms) AND result_menu_id IS NOT NULL", roomIds))
			.as("결정된 메뉴를 가리키는 방(방 ↔ 메뉴)이 있어야 한다")
			.isPositive();
		assertThat(count("SELECT count(*) FROM menu WHERE room_id IN (:rooms) AND merged_into_id IS NOT NULL", roomIds))
			.as("다른 메뉴에 들어간 메뉴(메뉴 → 메뉴)가 있어야 한다")
			.isPositive();

		makeOlder(codes, 8);
		int deleted = cleanupService.deleteExpiredRooms(clock.instant());

		assertThat(deleted).isEqualTo(codes.size());
		rows.forEach((table, ids) -> assertThat(remaining(table, ids)).as(table + "에 남은 행").isZero());
	}

	@Test
	@DisplayName("만든 지 7일이 안 된 방은 남긴다 (사용 통계에도 지운 방으로 남기지 않는다)")
	void keepsRecentRooms() throws Exception {
		TestRoom recent = api.createRoom(null);
		TestRoom old = api.createRoom(null);
		Long recentId = roomIds(List.of(recent.code())).getFirst();
		Long oldId = roomIds(List.of(old.code())).getFirst();
		makeOlder(List.of(recent.code()), 6);
		makeOlder(List.of(old.code()), 8);

		assertThat(cleanupService.deleteExpiredRooms(clock.instant())).isEqualTo(1);

		api.getRoom(recent.code(), recent.host()).andExpect(status().isOk());
		api.getRoom(old.code(), old.host()).andExpect(status().isNotFound());
		assertThat(archivedIds(List.of(recentId, oldId))).containsExactly(oldId);
	}

	@Test
	@DisplayName("지우기 전에 방마다 숫자 요약을 사용 통계에 남겨서, 통계로 보는 값이 지우기 전과 똑같다")
	void archivesStatsBeforeDeleting() throws Exception {
		List<String> codes = List.of(finishedByRevoteAfterMerging(), finishedByPick(), pickingRoom(),
				api.createRoom(null).code() /* 대기 중 */);
		List<Long> roomIds = roomIds(codes);
		makeOlder(codes, 8);
		Map<Long, Map<String, Object>> before = statsOf(roomIds);
		assertThat(before).as("아직 있는 방은 live_room_stat에서 센다").hasSize(codes.size());
		assertThat(archivedIds(roomIds)).isEmpty();

		cleanupService.deleteExpiredRooms(clock.instant());

		assertThat(roomIds(codes)).as("방은 지웠다").isEmpty();
		assertThat(archivedIds(roomIds)).as("지운 방은 room_stat에 한 줄씩 남는다")
			.containsExactlyInAnyOrderElementsOf(roomIds);
		assertThat(statsOf(roomIds)).as("통계(all_room_stat)로 보는 값은 칸마다 지우기 전과 같다").isEqualTo(before);
	}

	@Test
	@DisplayName("사용 통계의 숫자 요약이 방에서 일어난 일과 맞다")
	void statsSummarizeWhatHappened() throws Exception {
		Long revote = roomIds(List.of(finishedByRevoteAfterMerging())).getFirst();
		Long picked = roomIds(List.of(finishedByPick())).getFirst();
		Long waiting = roomIds(List.of(api.createRoom(null).code())).getFirst();
		Map<Long, Map<String, Object>> stats = statsOf(List.of(revote, picked, waiting));

		// 5명이 메뉴를 하나씩 냈다. 제육볶음 둘이 바로 정리되고, 할매집 제육을 "이 메뉴로 하기"로 옮겼다.
		// 투표: 2명이 표를 내고 3명이 "다 좋음". 재투표: 1명이 표를 내고 4명이 "다 좋음".
		assertThat(stats.get(revote)).containsEntry("status", "FINISHED")
			.containsEntry("result_reason", "REVOTE")
			.containsEntry("participant_count", 5L)
			.containsEntry("menu_count", 5L)
			.containsEntry("proposal_all_good_count", 0L)
			.containsEntry("merged_menu_count", 2L)
			.containsEntry("direct_merge_count", 1L)
			.containsEntry("vote_count", 2L)
			.containsEntry("vote_all_good_count", 3L)
			.containsEntry("revote_count", 1L)
			.containsEntry("revote_all_good_count", 4L)
			.containsEntry("pick_turn_count", 0L)
			// 방 만들기 본문이 없어서 기본 단계 시간이다.
			.containsEntry("proposal_seconds", (long) PhaseDurations.DEFAULT_PROPOSAL_SECONDS)
			.containsEntry("merge_seconds", (long) PhaseDurations.DEFAULT_MERGE_SECONDS)
			.containsEntry("vote_seconds", (long) PhaseDurations.DEFAULT_VOTE_SECONDS)
			.containsEntry("random_pick_seconds", (long) PhaseDurations.DEFAULT_RANDOM_PICK_SECONDS);
		assertThat(count("""
				SELECT count(*) FROM all_room_stat
				WHERE room_id IN (:rooms) AND created_at <= started_at AND started_at <= finished_at
				""", List.of(revote, picked)))
			.as("끝난 방은 만든 시각 ≤ 시작한 시각 ≤ 결정된 시각")
			.isEqualTo(2);

		assertThat(stats.get(picked)).containsEntry("status", "FINISHED")
			.containsEntry("result_reason", "PICKED")
			.containsEntry("participant_count", 2L)
			.containsEntry("menu_count", 0L)
			.containsEntry("proposal_all_good_count", 2L)
			.containsEntry("vote_count", 0L)
			.containsEntry("pick_turn_count", 1L);

		assertThat(stats.get(waiting)).containsEntry("status", "WAITING")
			.containsEntry("result_reason", null)
			.containsEntry("started_at", null)
			.containsEntry("finished_at", null)
			.containsEntry("participant_count", 1L)
			.containsEntry("menu_count", 0L);
	}

	@Test
	@DisplayName("요약을 남기지 못하면 그 묶음을 되돌려서 방도 지우지 않는다 (같은 방을 두 번 남길 수 없다)")
	void keepsRoomWhenArchivingFails() throws Exception {
		String code = api.createRoom(null).code();
		Long roomId = roomIds(List.of(code)).getFirst();
		makeOlder(List.of(code), 8);
		// 이 방의 요약이 이미 있는 것처럼 만든다. room_id가 기본 키라서 같은 방의 요약을 또 넣으면 실패한다.
		jdbc.update("INSERT INTO room_stat SELECT * FROM live_room_stat WHERE room_id = :id", Map.of("id", roomId));
		try {
			assertThatThrownBy(() -> cleanupService.deleteExpiredRooms(clock.instant()))
				.isInstanceOf(DuplicateKeyException.class);

			assertThat(roomIds(List.of(code))).as("지우지 않았다").containsExactly(roomId);
		}
		finally {
			// 다른 테스트의 정리가 이 방에 걸려 실패하지 않게, 가짜 요약을 지우고 방을 정리한다.
			jdbc.update("DELETE FROM room_stat WHERE room_id = :id", Map.of("id", roomId));
		}
		assertThat(cleanupService.deleteExpiredRooms(clock.instant())).isEqualTo(1);
		assertThat(archivedIds(List.of(roomId))).containsExactly(roomId);
	}

	@Test
	@DisplayName("사용 통계에는 숫자와 시각, 단계 이름만 남긴다 (메뉴 이름, 방 코드, 참여자 식별값을 남기는 칸이 없다)")
	void statsKeepNoNamesOrIdentifiers() {
		List<String> columns = jdbc.queryForList("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = DATABASE() AND table_name = 'room_stat'
				""", Map.of(), String.class);

		assertThat(columns)
			.as("칸이 바뀌었다. 더하는 칸이 사람이나 메뉴를 알아볼 수 있는 값이 아닌지 확인하고, 이 목록에도 더한다")
			.containsExactlyInAnyOrder("room_id", "created_at", "started_at", "finished_at", "status", "result_reason",
					"participant_count", "menu_count", "proposal_all_good_count", "merged_menu_count",
					"direct_merge_count", "vote_count", "vote_all_good_count", "revote_count", "revote_all_good_count",
					"pick_turn_count", "proposal_seconds", "merge_seconds", "vote_seconds", "random_pick_seconds");
	}

	@Test
	@DisplayName("정확히 7일 전에 만든 방은 남기고, 그보다 조금이라도 먼저 만든 방은 지운다")
	void deletesOnlyAfterSevenDays() throws Exception {
		TestRoom room = api.createRoom(null);
		// 다른 테스트가 만든 어떤 방보다도 먼저 만든 방이 되게 한다. 그래야 아래 기준 시각에 이 방만 걸린다.
		makeOlder(List.of(room.code()), 30);
		Instant createdAt = roomRepository.findByCode(room.code()).orElseThrow().getCreatedAt();
		Instant sevenDaysLater = createdAt.plus(RoomCleanupService.KEEP_FOR);

		assertThat(cleanupService.deleteExpiredRooms(sevenDaysLater)).isZero();
		assertThat(roomRepository.findByCode(room.code())).isPresent();

		// DB는 시각을 마이크로초까지 저장한다. 1마이크로초만 더 지나도 7일이 "지난" 것이다.
		assertThat(cleanupService.deleteExpiredRooms(sevenDaysLater.plusNanos(1_000))).isEqualTo(1);
		assertThat(roomRepository.findByCode(room.code())).isEmpty();
	}

	@Test
	@DisplayName("지운 방의 링크는 없는 방과 같다: 결과도 볼 수 없고, 새로 참여할 수도 없고, 원래 참여자도 들어갈 수 없다")
	void deletedRoomIsLikeNoRoom() throws Exception {
		TestRoom room = api.createRoom(null);
		api.nextPhase(room.code(), room.host(), "WAITING").andExpect(status().isOk());
		api.propose(room.code(), room.host(), "김밥").andExpect(status().isOk());
		// 혼자라서 제안하자마자 그 메뉴로 정해진다.
		api.getRoom(room.code(), room.host()).andExpect(jsonPath("$.room.status").value("FINISHED"));
		mockMvc.perform(get("/api/rooms/" + room.code() + "/result")).andExpect(status().isOk());

		makeOlder(List.of(room.code()), 8);
		cleanupService.deleteExpiredRooms(clock.instant());

		mockMvc.perform(get("/api/rooms/" + room.code() + "/result"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
		mockMvc.perform(post("/api/rooms/" + room.code() + "/participants"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
		api.getRoom(room.code(), room.host())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
	}

	@Test
	@DisplayName("한 번에 100개씩 나눠 지우고, 지울 방이 100개보다 많아도 모두 지운다")
	void deletesInBatches() throws Exception {
		List<String> codes = new ArrayList<>();
		for (int i = 0; i < RoomCleanupService.BATCH_SIZE + 1; i++) {
			codes.add(api.createRoom(null).code());
		}
		List<Long> ids = roomIds(codes);
		makeOlder(codes, 8);

		assertThat(cleanupService.deleteExpiredRooms(clock.instant())).isEqualTo(codes.size());
		assertThat(roomIds(codes)).isEmpty();
		assertThat(archivedIds(ids)).as("묶음마다 요약을 남긴다").hasSize(codes.size());
	}

	@Test
	@DisplayName("DB의 테이블이 이 테스트가 확인하는 테이블과 같다 (테이블을 새로 만들면 오래된 방 정리에도 더해야 한다)")
	void onlyKnownTablesExist() {
		List<String> tables = jdbc.queryForList("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
				""", Map.of(), String.class);
		Set<String> known = new TreeSet<>(ROWS_OF_ROOMS.keySet());
		known.add("flyway_schema_history"); // Flyway가 마이그레이션 기록을 남기는 테이블. 방과 상관없다
		known.add("room_stat"); // 사용 통계. 방을 지울 때 남기는 숫자 요약이라 지우지 않는다(방을 가리키지도 않는다)

		assertThat(tables)
			.as("테이블 목록이 바뀌었다. 새 테이블에 방에 딸린 행이 생기면 RoomCleanupService가 그 행도 지우게 하고, "
					+ "이 테스트의 ROWS_OF_ROOMS에도 더한다")
			.containsExactlyInAnyOrderElementsOf(known);
	}

	/**
	 * 이름이 같은 메뉴 정리, "이 메뉴로 하기", 투표, 재투표를 거쳐 끝난 방.
	 * 결정된 메뉴를 가리키는 방과, 다른 메뉴에 들어간 메뉴가 생긴다.
	 */
	private String finishedByRevoteAfterMerging() throws Exception {
		// 제육볶음 둘은 이름이 같아서 바로 하나로 정리된다. 할매집 제육은 "이 메뉴로 하기"로 제육볶음에 넣는다.
		MergingRoom room = api.mergingRoom(null, "제육볶음", "제육볶음", "할매집 제육", "김밥", "라면");
		String code = room.code();
		api.mergeInto(code, room.person(2), api.menuIdNamed(code, room.host(), "제육볶음")).andExpect(status().isOk());
		api.nextPhase(code, room.host(), "MERGING").andExpect(status().isOk());

		// 김밥과 라면이 1점씩 동점이라 재투표를 하고, 재투표에서 김밥으로 정해진다.
		String kimbap = api.menuIdNamed(code, room.host(), "김밥");
		String ramen = api.menuIdNamed(code, room.host(), "라면");
		api.vote(code, room.person(3), Map.of(kimbap, 1)).andExpect(status().isOk());
		api.vote(code, room.person(4), Map.of(ramen, 1)).andExpect(status().isOk());
		for (int i : new int[] { 0, 1, 2 }) {
			api.voteAllGood(code, room.person(i)).andExpect(status().isOk());
		}
		api.getRoom(code, room.host()).andExpect(jsonPath("$.room.status").value("REVOTING"));
		api.vote(code, room.person(3), Map.of(kimbap, 1)).andExpect(status().isOk());
		for (int i : new int[] { 0, 1, 2, 4 }) {
			api.voteAllGood(code, room.person(i)).andExpect(status().isOk());
		}
		api.getRoom(code, room.host()).andExpect(jsonPath("$.room.result.name").value("김밥"));
		return code;
	}

	/** 아무도 메뉴를 내지 않아 랜덤 선택으로 가고, 뽑힌 사람이 메뉴를 정해서 끝난 방 */
	private String finishedByPick() throws Exception {
		VotingRoom room = api.randomPickRoom(null, 2);
		api.decidePick(room.code(), api.picker(room.code(), room.people()), "떡볶이").andExpect(status().isOk());
		return room.code();
	}

	/** 랜덤 선택에서 뽑힌 사람이 아직 정하는 중인 방 (끝나지 않은 방) */
	private String pickingRoom() throws Exception {
		return api.randomPickRoom(null, 3).code();
	}

	/** 방들을 days일 먼저 만든 것으로 바꾼다. DB 안에서 빼기만 해서 시간대 변환이 끼어들지 않는다. */
	private void makeOlder(List<String> codes, int days) {
		jdbc.update("UPDATE room SET created_at = created_at - INTERVAL :days DAY WHERE code IN (:codes)",
				Map.of("days", days, "codes", codes));
	}

	private List<Long> roomIds(List<String> codes) {
		return jdbc.queryForList("SELECT id FROM room WHERE code IN (:codes)", Map.of("codes", codes), Long.class);
	}

	/** 방들에 딸린 행의 번호를 테이블마다 모은다. */
	private Map<String, List<Long>> rowsOf(List<Long> roomIds) {
		Map<String, List<Long>> rows = new LinkedHashMap<>();
		ROWS_OF_ROOMS
			.forEach((table, sql) -> rows.put(table, jdbc.queryForList(sql, Map.of("rooms", roomIds), Long.class)));
		return rows;
	}

	/** 이 행들 중 아직 남아 있는 행 수 */
	private long remaining(String table, List<Long> ids) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE id IN (:ids)", Map.of("ids", ids),
				Long.class);
	}

	private long count(String sql, List<Long> roomIds) {
		return jdbc.queryForObject(sql, Map.of("rooms", roomIds), Long.class);
	}

	/** 방들 중 사용 통계에 지운 방으로 남은(room_stat에 줄이 있는) 방의 번호 */
	private List<Long> archivedIds(List<Long> roomIds) {
		return jdbc.queryForList("SELECT room_id FROM room_stat WHERE room_id IN (:rooms)", Map.of("rooms", roomIds),
				Long.class);
	}

	/**
	 * 통계를 볼 때 쓰는 all_room_stat에서 방들의 줄을 방 번호별로 모은다. 아직 있는 방은 live_room_stat에서, 지운 방은 room_stat에서 온다.
	 * 숫자는 모두 long으로 맞춘다(COUNT는 BIGINT, 단계 시간은 INT라서).
	 */
	private Map<Long, Map<String, Object>> statsOf(List<Long> roomIds) {
		Map<Long, Map<String, Object>> stats = new TreeMap<>();
		for (Map<String, Object> row : jdbc.queryForList("SELECT * FROM all_room_stat WHERE room_id IN (:rooms)",
				Map.of("rooms", roomIds))) {
			Map<String, Object> values = new LinkedHashMap<>();
			row.forEach((column, value) -> values.put(column, value instanceof Number number ? number.longValue() : value));
			Long roomId = (Long) values.get("room_id");
			assertThat(stats.put(roomId, values)).as("방 " + roomId + "이 통계에 두 줄 있다").isNull();
		}
		return stats;
	}

}
