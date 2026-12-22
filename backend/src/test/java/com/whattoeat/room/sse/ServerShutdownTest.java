package com.whattoeat.room.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.whattoeat.IntegrationTest;
import com.whattoeat.WhatToEatApplication;
import com.whattoeat.room.web.ParticipantCookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 서버를 끌 때(배포할 때) 열려 있는 방 화면(SSE) 때문에 늦게 꺼지지 않는지 본다.
 * 끄는 일을 직접 해야 해서, 다른 테스트가 같이 쓰는 서버가 아니라 테스트마다 서버를 따로 띄운다. MySQL은 같이 쓴다.
 */
@IntegrationTest
class ServerShutdownTest {

	private static final Pattern CODE = Pattern.compile("\"code\":\"([0-9A-Za-z]{10})\"");

	private static final Duration WAIT = Duration.ofSeconds(10);

	@Autowired
	MySQLContainer mysql;

	private final HttpClient http = HttpClient.newHttpClient();

	@Test
	@DisplayName("방 화면(SSE)이 열려 있어도 서버를 끄면 바로 꺼지고, 열려 있던 연결은 끝난다")
	void shutsDownQuicklyWithOpenRoomScreen() throws Exception {
		ConfigurableApplicationContext server = startServer();
		try {
			int port = portOf(server);
			Room room = createRoom(port);

			try (SseTestConnection events = openRoomScreen(port, room)) {
				events.nextEventData(RoomEventBroadcaster.ROOM_EVENT, WAIT);

				long started = System.nanoTime();
				server.close();
				Duration took = Duration.ofNanos(System.nanoTime() - started);
				System.out.println("[shutdown] took " + took.toMillis() + " ms");

				assertThat(took).isLessThan(Duration.ofSeconds(5));
				assertThat(events.awaitEnd(WAIT)).as("열려 있던 방 화면 연결이 끝난다").isTrue();
			}
		}
		finally {
			server.close();
		}
	}

	@Test
	@DisplayName("서버가 꺼지기 시작한 뒤에 연 방 화면(SSE) 연결은 받자마자 끝난다")
	void closesNewRoomScreenWhileShuttingDown() throws Exception {
		ConfigurableApplicationContext server = startServer();
		try {
			int port = portOf(server);
			Room room = createRoom(port);

			// 서버를 다 끄면 새 연결을 보낼 수 없으므로, 방 화면 연결을 맡은 부분만 꺼지기 시작한 상태로 만든다.
			server.getBean(RoomEventBroadcaster.class).stop();

			try (SseTestConnection events = openRoomScreen(port, room)) {
				assertThat(events.awaitEnd(WAIT)).as("연결이 바로 끝난다").isTrue();
				assertThat(events.pollEventData(RoomEventBroadcaster.ROOM_EVENT, Duration.ZERO)).as("방 상태를 보내지 않는다")
					.isEmpty();
			}
		}
		finally {
			server.close();
		}
	}

	private ConfigurableApplicationContext startServer() {
		return new SpringApplicationBuilder(WhatToEatApplication.class).run("--server.port=0",
				"--spring.datasource.url=" + mysql.getJdbcUrl(), "--spring.datasource.username=" + mysql.getUsername(),
				"--spring.datasource.password=" + mysql.getPassword(), "--spring.main.banner-mode=off");
	}

	private static int portOf(ConfigurableApplicationContext server) {
		return ((WebServerApplicationContext) server).getWebServer().getPort();
	}

	/** 방을 만든다. 만든 사람(방장)의 쿠키로 방 화면을 열 수 있다. */
	private Room createRoom(int port) throws Exception {
		HttpResponse<String> created = http.send(HttpRequest.newBuilder(uri(port, "/api/rooms"))
			.timeout(WAIT)
			.POST(HttpRequest.BodyPublishers.noBody())
			.build(), HttpResponse.BodyHandlers.ofString());
		return new Room(codeOf(created.body()), cookieOf(created));
	}

	private SseTestConnection openRoomScreen(int port, Room room) throws Exception {
		return SseTestConnection.open(http, uri(port, "/api/rooms/" + room.code() + "/events"), room.cookie());
	}

	private static URI uri(int port, String path) {
		return URI.create("http://localhost:" + port + path);
	}

	private static String codeOf(String body) {
		Matcher matcher = CODE.matcher(body);
		assertThat(matcher.find()).as("응답에 방 코드가 있다: %s", body).isTrue();
		return matcher.group(1);
	}

	/** Set-Cookie 헤더에서 "이름=값" 부분만 꺼내 Cookie 헤더로 다시 보낼 수 있게 한다. */
	private static String cookieOf(HttpResponse<String> response) {
		String setCookie = response.headers().firstValue("Set-Cookie").orElseThrow();
		assertThat(setCookie).startsWith(ParticipantCookie.NAME + "=");
		return setCookie.substring(0, setCookie.indexOf(';'));
	}

	/** 만든 방의 코드와, 방장으로 들어가는 쿠키("이름=값"). */
	private record Room(String code, String cookie) {
	}

}
