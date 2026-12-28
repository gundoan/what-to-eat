package com.whattoeat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * V11 마이그레이션이 이미 있던 방에 시작한 시각과 결정된 시각을 알 수 있는 만큼만 채우는지 확인한다.
 * 다른 통합 테스트는 빈 DB에 한 번에 올리므로 채울 방이 없다. 그래서 V6MigrationTest처럼 이 테스트만 쓰는 MySQL을 따로 띄워
 * V10까지 올리고, 단계마다 방을 하나씩 넣은 뒤 V11을 올려서 본다.
 */
@Testcontainers
class V11MigrationTest {

	@Container
	static final MySQLContainer mysql = new MySQLContainer(TestcontainersConfiguration.MYSQL_IMAGE);

	static final LocalDateTime CREATED = LocalDateTime.of(2026, 12, 20, 12, 0);

	/** 방마다 지금 단계가 시작된 시각(phase_started_at). V11은 이 값으로 채운다. */
	static final LocalDateTime PHASE_STARTED = CREATED.plusMinutes(3);

	static JdbcTemplate db;

	@BeforeAll
	static void migrateOldRooms() {
		db = new JdbcTemplate(
				new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword()));
		migrateTo("10");

		room(1, "FINISHED01", "FINISHED", PHASE_STARTED); // 끝남: 결정되는 순간 phase_started_at이 그 시각으로 바뀌었다
		room(2, "PROPOSING2", "PROPOSING", PHASE_STARTED); // 제안 중: phase_started_at이 시작한 시각이다
		room(3, "VOTINGNOW3", "VOTING", PHASE_STARTED); // 투표 중: 언제 시작했는지 알 수 없다
		room(4, "WAITING004", "WAITING", null); // 대기 중: 아직 시작하지 않았다

		migrateTo("11");
	}

	@Test
	@DisplayName("끝난 방은 결정된 시각을 채우고, 시작한 시각은 알 수 없어서 비워 둔다")
	void fillsFinishedAtOfFinishedRooms() {
		assertThat(times(1)).containsEntry("started_at", null).containsEntry("finished_at", PHASE_STARTED);
	}

	@Test
	@DisplayName("제안 중인 방은 시작한 시각을 채운다")
	void fillsStartedAtOfProposingRooms() {
		assertThat(times(2)).containsEntry("started_at", PHASE_STARTED).containsEntry("finished_at", null);
	}

	@Test
	@DisplayName("그 사이 단계에 있는 방과 대기 중인 방은 비워 둔다")
	void leavesOtherRoomsEmpty() {
		assertThat(times(3)).containsEntry("started_at", null).containsEntry("finished_at", null);
		assertThat(times(4)).containsEntry("started_at", null).containsEntry("finished_at", null);
	}

	private static void migrateTo(String version) {
		Flyway.configure()
			.dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
			.target(version)
			.load()
			.migrate();
	}

	/** 단계 시간은 모두 기본값(제안·정리·투표 5분, 랜덤 선택 1분) */
	private static void room(long id, String code, String status, LocalDateTime phaseStartedAt) {
		db.update("""
				insert into room (id, code, status, proposal_seconds, merge_seconds, vote_seconds, random_pick_seconds,
				                  created_at, phase_started_at)
				values (?, ?, ?, 300, 300, 300, 60, ?, ?)
				""", id, code, status, CREATED, phaseStartedAt);
	}

	private static Map<String, Object> times(long roomId) {
		return db.queryForMap("select started_at, finished_at from room where id = ?", roomId);
	}

}
