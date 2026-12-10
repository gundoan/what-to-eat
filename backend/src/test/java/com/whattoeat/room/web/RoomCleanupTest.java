package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.TreeSet;

import com.whattoeat.IntegrationTest;
import com.whattoeat.room.application.RoomCleanupService;
import com.whattoeat.room.domain.RoomRepository;
import com.whattoeat.room.web.RoomApiClient.MergingRoom;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import com.whattoeat.room.web.RoomApiClient.VotingRoom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 오래된 방 정리(기능 8): 만든 지 7일이 지난 방은 끝났든 아니든, 방에 딸린 기록까지 모두 지운다.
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
	@DisplayName("만든 지 7일이 안 된 방은 남긴다")
	void keepsRecentRooms() throws Exception {
		TestRoom recent = api.createRoom(null);
		TestRoom old = api.createRoom(null);
		makeOlder(List.of(recent.code()), 6);
		makeOlder(List.of(old.code()), 8);

		assertThat(cleanupService.deleteExpiredRooms(clock.instant())).isEqualTo(1);

		api.getRoom(recent.code(), recent.host()).andExpect(status().isOk());
		api.getRoom(old.code(), old.host()).andExpect(status().isNotFound());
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
		makeOlder(codes, 8);

		assertThat(cleanupService.deleteExpiredRooms(clock.instant())).isEqualTo(codes.size());
		assertThat(roomIds(codes)).isEmpty();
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

}
