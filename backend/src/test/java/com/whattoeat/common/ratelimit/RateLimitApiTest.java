package com.whattoeat.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import com.whattoeat.IntegrationTest;
import com.whattoeat.WhatToEatApplication;
import com.whattoeat.room.application.RoomPresence;
import com.whattoeat.room.application.RoomService;
import com.whattoeat.room.sse.RoomEventBroadcaster;
import com.whattoeat.room.sse.SseTestConnection;
import com.whattoeat.room.web.ParticipantCookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 요청 수 제한을 실제 HTTP로 확인한다.
 * <p>
 * 다른 통합 테스트는 한도를 아주 크게 두고 돌아서, 한도를 낮춘 서버를 따로 띄운다. MySQL은 같이 쓴다.
 * 이 테스트는 서버에 127.0.0.1에서 직접 보내므로, 서버 입장에서는 이 테스트가 Caddy 같은 앞단이다.
 * 그래서 X-Forwarded-For에 적은 IP를 손님 IP로 믿는다. 테스트마다 다른 IP(문서용 주소 203.0.113.x)를 써서 서로 섞이지 않게 한다.
 * </p>
 */
@IntegrationTest
class RateLimitApiTest {

	private static final Pattern CODE = Pattern.compile("\"code\":\"([0-9A-Za-z]{10})\"");

	private static final Duration WAIT = Duration.ofSeconds(10);

	/** 아무 API나 하나. 없는 방이라 404지만 요청 수에는 들어간다. */
	private static final String SOME_API = "/api/rooms/NoSuchRoom/result";

	/** 방 화면 연결에서 방 상태를 보내는 이벤트 이름(RoomEventBroadcaster.ROOM_EVENT) */
	private static final String ROOM_EVENT = "room";

	/** 한도를 낮춘 서버. 모든 요청은 한 번에 10개, 방 만들기는 한 번에 2개, 방 화면 연결은 동시에 2개. 토큰은 1시간에 1개씩만 다시 찬다. */
	private static ConfigurableApplicationContext server;

	private static int port;

	private final HttpClient http = HttpClient.newHttpClient();

	@BeforeAll
	static void startLimitedServer(@Autowired MySQLContainer mysql) {
		server = startServer(mysql, "--app.rate-limit.requests.capacity=10",
				"--app.rate-limit.requests.refill-interval=1h", "--app.rate-limit.room-creation.capacity=2",
				"--app.rate-limit.room-creation.refill-interval=1h", "--app.rate-limit.connections-per-ip=2");
		port = portOf(server);
	}

	@AfterAll
	static void stopLimitedServer() {
		if (server != null) {
			server.close();
		}
	}

	@Test
	@DisplayName("한 IP에서 한도(10개)를 넘게 보내면 429와 함께, 몇 초 뒤에 다시 하면 되는지(Retry-After)를 알려 준다")
	void rejectsRequestsOverLimit() throws Exception {
		String ip = "203.0.113.1";
		for (int i = 0; i < 10; i++) {
			assertThat(get(SOME_API, ip).statusCode()).isEqualTo(404);
		}

		HttpResponse<String> rejected = get(SOME_API, ip);

		assertThat(rejected.statusCode()).isEqualTo(429);
		assertThat(rejected.headers().firstValue("Retry-After")).as("토큰이 1시간에 1개씩 다시 차는 서버다")
			.hasValueSatisfying(seconds -> assertThat(Long.parseLong(seconds)).isBetween(3500L, 3600L));
		assertThat(rejected.body()).contains("\"code\":\"TOO_MANY_REQUESTS\"", "요청이 너무 많습니다");
	}

	@Test
	@DisplayName("손님 IP는 앞단이 X-Forwarded-For에 적어 준 값으로 센다. 한 IP가 한도에 걸려도 다른 IP는 그대로 쓸 수 있다")
	void countsEachForwardedIpSeparately() throws Exception {
		String busy = "203.0.113.2";
		for (int i = 0; i < 10; i++) {
			get(SOME_API, busy);
		}
		assertThat(get(SOME_API, busy).statusCode()).isEqualTo(429);

		assertThat(get(SOME_API, "203.0.113.3").statusCode()).as("다른 IP").isEqualTo(404);
	}

	@Test
	@DisplayName("방 만들기에는 한도(2개)가 하나 더 있다. 주소 모양을 바꿔 보내도(;x=1) 피할 수 없다")
	void limitsRoomCreationSeparately() throws Exception {
		String ip = "203.0.113.4";
		assertThat(post("/api/rooms", ip).statusCode()).isEqualTo(201);
		assertThat(post("/api/rooms", ip).statusCode()).isEqualTo(201);

		HttpResponse<String> third = post("/api/rooms;x=1", ip);

		assertThat(third.statusCode()).isEqualTo(429);
		assertThat(third.body()).contains("\"code\":\"TOO_MANY_REQUESTS\"");
		assertThat(get(SOME_API, ip).statusCode()).as("다른 요청은 아직 한도가 남았다").isEqualTo(404);
	}

	@Test
	@DisplayName("한 IP에서 동시에 열 수 있는 방 화면 연결(2개)을 넘으면 429로 거절하고, 다른 IP는 그대로 열 수 있다")
	void limitsOpenRoomScreensPerIp() throws Exception {
		String ip = "203.0.113.5";
		Room room = createRoom(port, ip);
		URI events = uri(port, "/api/rooms/" + room.code() + "/events");

		try (SseTestConnection first = SseTestConnection.open(http, events, room.cookie(), ip);
				SseTestConnection second = SseTestConnection.open(http, events, room.cookie(), ip)) {
			HttpResponse<String> third = http.send(HttpRequest.newBuilder(events)
				.timeout(WAIT)
				.header("Accept", "text/event-stream")
				.header("Cookie", room.cookie())
				.header("X-Forwarded-For", ip)
				.GET()
				.build(), HttpResponse.BodyHandlers.ofString());

			assertThat(third.statusCode()).isEqualTo(429);
			assertThat(third.headers().firstValue("Retry-After")).as("화면이 끊긴 연결을 다시 여는 간격").hasValue("5");
			assertThat(third.body()).contains("\"code\":\"TOO_MANY_REQUESTS\"");

			try (SseTestConnection otherIp = SseTestConnection.open(http, events, room.cookie(), "203.0.113.6")) {
				otherIp.nextEventData(ROOM_EVENT, WAIT);
			}
		}
	}

	@Test
	@DisplayName("방 화면 연결이 처음 화면 정보를 읽다가 실패해도(DB 연결을 못 받음) 접속 중이나 그 IP의 연결 수에 남지 않는다")
	void forgetsConnectionWhenFirstSendFails(@Autowired MySQLContainer mysql) throws Exception {
		// DB 연결을 하나만 두고 테스트가 그 연결을 쥐고 있으면, 서버는 0.25초를 기다린 뒤 방 상태를 읽지 못하고 실패한다.
		// 연결 수가 남으면 다음 연결이 거절되도록 IP마다 1개만 열 수 있게 한다.
		try (ConfigurableApplicationContext small = startServer(mysql, "--spring.datasource.hikari.maximum-pool-size=1",
				"--spring.datasource.hikari.connection-timeout=250", "--server.tomcat.threads.max=4",
				"--app.rate-limit.connections-per-ip=1")) {
			int smallPort = portOf(small);
			String ip = "203.0.113.7";
			Room room = createRoom(smallPort, ip);
			long participantId = small.getBean(RoomService.class).verifyParticipant(room.code(), tokenOf(room.cookie()));
			RoomEventBroadcaster broadcaster = small.getBean(RoomEventBroadcaster.class);

			try (Connection held = small.getBean(DataSource.class).getConnection()) {
				assertThatThrownBy(() -> broadcaster.subscribe(room.code(), participantId, ip))
					.isInstanceOf(RuntimeException.class);
			}

			assertThat(small.getBean(RateLimiter.class).openConnections(ip)).isZero();
			assertThat(small.getBean(RoomPresence.class).connectedParticipantIds(room.code())).isEmpty();
			try (SseTestConnection events = SseTestConnection.open(http,
					uri(smallPort, "/api/rooms/" + room.code() + "/events"), room.cookie(), ip)) {
				events.nextEventData(ROOM_EVENT, WAIT);
			}
		}
	}

	private HttpResponse<String> get(String path, String forwardedFor) throws Exception {
		return http.send(HttpRequest.newBuilder(uri(port, path))
			.timeout(WAIT)
			.header("X-Forwarded-For", forwardedFor)
			.GET()
			.build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> post(String path, String forwardedFor) throws Exception {
		return post(port, path, forwardedFor);
	}

	private HttpResponse<String> post(int serverPort, String path, String forwardedFor) throws Exception {
		return http.send(HttpRequest.newBuilder(uri(serverPort, path))
			.timeout(WAIT)
			.header("X-Forwarded-For", forwardedFor)
			.POST(HttpRequest.BodyPublishers.noBody())
			.build(), HttpResponse.BodyHandlers.ofString());
	}

	/** 방을 만든다. 만든 사람(방장)의 쿠키로 방 화면을 열 수 있다. */
	private Room createRoom(int serverPort, String forwardedFor) throws Exception {
		HttpResponse<String> created = post(serverPort, "/api/rooms", forwardedFor);
		assertThat(created.statusCode()).isEqualTo(201);
		Matcher matcher = CODE.matcher(created.body());
		assertThat(matcher.find()).as("응답에 방 코드가 있다: %s", created.body()).isTrue();
		String setCookie = created.headers().firstValue("Set-Cookie").orElseThrow();
		assertThat(setCookie).startsWith(ParticipantCookie.NAME + "=");
		return new Room(matcher.group(1), setCookie.substring(0, setCookie.indexOf(';')));
	}

	private static ConfigurableApplicationContext startServer(MySQLContainer mysql, String... settings) {
		List<String> args = new ArrayList<>(List.of("--server.port=0", "--spring.datasource.url=" + mysql.getJdbcUrl(),
				"--spring.datasource.username=" + mysql.getUsername(),
				"--spring.datasource.password=" + mysql.getPassword(), "--spring.main.banner-mode=off",
				"--app.rate-limit.enabled=true"));
		args.addAll(List.of(settings));
		return new SpringApplicationBuilder(WhatToEatApplication.class).run(args.toArray(String[]::new));
	}

	private static int portOf(ConfigurableApplicationContext context) {
		return ((WebServerApplicationContext) context).getWebServer().getPort();
	}

	private static URI uri(int serverPort, String path) {
		return URI.create("http://localhost:" + serverPort + path);
	}

	/** "이름=값" 모양의 쿠키에서 값(참여자 식별값)만 꺼낸다. */
	private static String tokenOf(String cookie) {
		return cookie.substring(cookie.indexOf('=') + 1);
	}

	/** 만든 방의 코드와, 방장으로 들어가는 쿠키("이름=값"). */
	private record Room(String code, String cookie) {
	}

}
