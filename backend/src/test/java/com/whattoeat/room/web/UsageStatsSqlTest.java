package com.whattoeat.room.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.whattoeat.IntegrationTest;
import com.whattoeat.room.web.RoomApiClient.TestRoom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 서버에서 사용 통계를 볼 때 쓰는 SQL(deploy/usage-stats.sql)이 지금 DB 구조에서 그대로 도는지 확인한다.
 * 이 파일은 앱이 쓰지 않고 사람이 서버에서 직접 실행해서, 테이블을 바꿨을 때 깨져도 앱의 다른 테스트로는 알 수 없다.
 */
@IntegrationTest
class UsageStatsSqlTest {

	/** 테스트는 backend 폴더에서 돈다. */
	static final Path USAGE_STATS_SQL = Path.of("../deploy/usage-stats.sql");

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	@DisplayName("통계 SQL은 조회(SELECT)만 하고, 모든 조회가 지금 DB에서 오류 없이 돈다")
	void runsEveryQuery() throws Exception {
		// 이 테스트가 가장 먼저 돌아도 볼 방이 있게 한다. 대기 중인 방과, 혼자 시작해서 메뉴를 내자마자 결정된 방이다.
		RoomApiClient api = new RoomApiClient(mockMvc);
		api.createRoom(null);
		TestRoom finished = api.createRoom(null);
		api.nextPhase(finished.code(), finished.host(), "WAITING").andExpect(status().isOk());
		api.propose(finished.code(), finished.host(), "김밥").andExpect(status().isOk());

		List<String> statements = statementsOf(Files.readString(USAGE_STATS_SQL));

		assertThat(statements).as("조회 7개(전체, 날짜별, 끝난 방식, 참여 인원별, 기능, 시간대, 단계 시간)").hasSize(7);
		for (String statement : statements) {
			assertThat(statement).as("운영 DB에 root로 실행하므로 읽기만 해야 한다").containsPattern("^(SELECT|WITH)\\s");
			List<Map<String, Object>> rows = jdbc.queryForList(statement);
			assertThat(rows).as(statement).isNotEmpty();
		}
	}

	/** -- 주석 줄을 빼고 ; 으로 나눈다. 이 파일에는 문자열 안에 ; 를 쓰지 않는다. */
	private static List<String> statementsOf(String script) {
		String withoutComments = script.lines()
			.filter(line -> !line.strip().startsWith("--"))
			.reduce("", (joined, line) -> joined + line + "\n");
		return Arrays.stream(withoutComments.split(";")).map(String::strip).filter(sql -> !sql.isEmpty()).toList();
	}

}
