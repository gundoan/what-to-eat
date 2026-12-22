package com.whattoeat.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.concurrent.Executor;

import javax.sql.DataSource;

import com.whattoeat.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.tomcat.util.threads.ThreadPoolExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;

/**
 * 요청을 처리하는 스레드 수가 DB 연결 수와 같은지 본다(결정 82번).
 * <p>
 * application.yml에서 스레드 수는 DB 연결 수를 따르게 묶여 있다. 누가 한쪽만 숫자로 바꾸거나, 설정 이름을 잘못 써서
 * Tomcat이 기본값(200)을 쓰게 되면 여기서 잡힌다. 그래서 설정 파일이 아니라 실제로 뜬 Tomcat과 커넥션 풀에서 값을 읽는다.
 */
@IntegrationTest
class RequestThreadsTest {

	@Autowired
	WebServerApplicationContext context;

	@Autowired
	DataSource dataSource;

	@Test
	@DisplayName("요청을 처리하는 스레드 수는 DB 연결 수와 같다")
	void requestThreadsMatchDbConnections() throws SQLException {
		int connections = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();

		assertThat(requestThreads()).as("요청을 처리하는 스레드 수").isEqualTo(connections);
	}

	/** 실제로 뜬 Tomcat이 요청을 처리하는 스레드의 최대 수. */
	private int requestThreads() {
		Executor executor = ((TomcatWebServer) context.getWebServer()).getTomcat()
			.getConnector()
			.getProtocolHandler()
			.getExecutor();
		return ((ThreadPoolExecutor) executor).getMaximumPoolSize();
	}

}
