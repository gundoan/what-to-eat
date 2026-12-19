package com.whattoeat.room.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;
import com.whattoeat.IntegrationTest;
import com.whattoeat.room.web.ParticipantCookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 방 상태를 바꾸는 요청이 한꺼번에 몰려도, SSE로 보내는 일 때문에 요청이 멈추지 않는지 확인한다.
 *
 * <p>
 * 고치기 전에는 요청이 커밋한 뒤 쓰던 DB 연결을 아직 쥔 채로, SSE로 보낼 방 상태를 읽으려고 연결을 하나 더 달라고 했다.
 * 연결은 10개(HikariCP 기본값)라서 이런 요청이 10개 겹치면 서로 하나씩 더 기다리다 30초 동안 멈췄다(결정 75번).
 * 방 화면(SSE)을 연 사람이 있어야 보내는 일이 생기므로, 테스트마다 SSE 연결을 먼저 연다.
 * </p>
 */
@IntegrationTest
class RoomEventsConcurrencyTest {

	/** DB 연결 수(10개)보다 많이 보내야 멈춤이 생긴다. */
	private static final int CONCURRENT = 20;

	/** 멈추면 DB 연결을 30초 기다리다 실패한다. 그보다 훨씬 짧게 잡는다. */
	private static final Duration LIMIT = Duration.ofSeconds(10);

	private static final Duration WAIT = Duration.ofSeconds(10);

	/** 멈췄을 때도 응답(성공이든 실패든)을 받아서 확인할 수 있게, DB 연결을 기다리는 30초보다 길게 기다린다. */
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

	private static final Pattern CODE = Pattern.compile("\"code\":\"([0-9A-Za-z]{10})\"");

	@LocalServerPort
	int port;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@Test
	@DisplayName("방 화면을 연 사람이 있는 방에 20명이 동시에 들어와도 바로 모두 들어오고, 화면은 21명을 받는다")
	void concurrentJoinsToOneWatchedRoom() throws Exception {
		HttpResponse<String> created = post("/api/rooms");
		String code = codeOf(created.body());

		try (SseTestConnection events = connect(code, cookieOf(created))) {
			events.nextEventData(RoomEventBroadcaster.ROOM_EVENT, WAIT); // 처음 화면

			long started = System.nanoTime();
			List<Integer> statuses = allAtOnce(CONCURRENT, index -> post("/api/rooms/" + code + "/participants").statusCode());
			Duration took = Duration.ofNanos(System.nanoTime() - started);

			assertThat(took).as("DB 연결을 기다리다 멈추면 30초가 걸린다").isLessThan(LIMIT);
			assertThat(statuses).as("DB 연결을 기다리다 시간이 다 되면 500으로 실패한다").containsOnly(201);
			awaitParticipantCount(events, 1 + CONCURRENT);
		}
	}

	@Test
	@DisplayName("방 화면이 열린 서로 다른 방 20곳에 한 명씩 동시에 들어와도 멈추지 않고, 방마다 화면이 갱신된다")
	void concurrentJoinsAcrossWatchedRooms() throws Exception {
		List<String> codes = new ArrayList<>();
		List<SseTestConnection> connections = new ArrayList<>();
		try {
			for (int i = 0; i < CONCURRENT; i++) {
				HttpResponse<String> created = post("/api/rooms");
				SseTestConnection events = connect(codeOf(created.body()), cookieOf(created));
				connections.add(events);
				codes.add(codeOf(created.body()));
				events.nextEventData(RoomEventBroadcaster.ROOM_EVENT, WAIT); // 처음 화면
			}

			long started = System.nanoTime();
			List<Integer> statuses = allAtOnce(CONCURRENT,
					index -> post("/api/rooms/" + codes.get(index) + "/participants").statusCode());
			Duration took = Duration.ofNanos(System.nanoTime() - started);

			assertThat(took).as("방이 달라도 DB 연결은 서버 전체가 나눠 쓰므로, 고치기 전에는 30초가 걸렸다").isLessThan(LIMIT);
			assertThat(statuses).containsOnly(201);
			for (SseTestConnection events : connections) {
				awaitParticipantCount(events, 2);
			}
		}
		finally {
			connections.forEach(SseTestConnection::close);
		}
	}

	/**
	 * 참여 인원이 expected인 방 상태를 받을 때까지 기다린다.
	 * 변경이 몰리면 중간 상태는 하나로 합쳐 보내므로(최신 상태만 보내면 되므로), 마지막 인원만 확인한다.
	 * 받는 동안 버전이 줄어든 적이 없는지도 확인한다. 줄었다면 옛 상태가 새 상태보다 늦게 도착한 것이다.
	 */
	private static void awaitParticipantCount(SseTestConnection events, int expected) throws InterruptedException {
		long deadline = System.nanoTime() + WAIT.toNanos();
		int last = -1;
		long lastVersion = -1;
		while (true) {
			Duration remaining = Duration.ofNanos(Math.max(deadline - System.nanoTime(), 0));
			Optional<String> data = events.pollEventData(RoomEventBroadcaster.ROOM_EVENT, remaining);
			if (data.isEmpty()) {
				throw new AssertionError("화면이 참여 인원 " + expected + "명을 " + WAIT.toSeconds() + "초 안에 받지 못했다"
						+ "(마지막으로 받은 인원: " + last + "명)");
			}
			long version = JsonPath.<Number>read(data.get(), "$.room.version").longValue();
			assertThat(version).as("SSE로 받는 방 상태의 버전은 줄지 않는다").isGreaterThanOrEqualTo(lastVersion);
			lastVersion = version;
			last = JsonPath.read(data.get(), "$.room.participantCount");
			if (last == expected) {
				return;
			}
		}
	}

	/** 작업 count개를 출발선에 세웠다가 한꺼번에 출발시키고, 결과를 순서대로 모은다. 하나라도 예외를 던지면 테스트가 실패한다. */
	private static <T> List<T> allAtOnce(int count, IndexedCall<T> call) throws Exception {
		CountDownLatch ready = new CountDownLatch(count);
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
			List<Future<T>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				int index = i;
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await();
					return call.call(index);
				}));
			}
			ready.await();
			start.countDown();
			List<T> results = new ArrayList<>();
			for (Future<T> future : futures) {
				results.add(future.get(REQUEST_TIMEOUT.toSeconds() + 10, TimeUnit.SECONDS));
			}
			return results;
		}
	}

	@FunctionalInterface
	private interface IndexedCall<T> {

		T call(int index) throws Exception;

	}

	private SseTestConnection connect(String code, String cookie) throws Exception {
		return SseTestConnection.open(http, uri("/api/rooms/" + code + "/events"), cookie);
	}

	private HttpResponse<String> post(String path) throws Exception {
		return http.send(HttpRequest.newBuilder(uri(path))
			.timeout(REQUEST_TIMEOUT)
			.POST(HttpRequest.BodyPublishers.noBody())
			.build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	private static String codeOf(String body) {
		Matcher matcher = CODE.matcher(body);
		assertThat(matcher.find()).as("응답에 방 코드가 있어야 한다: " + body).isTrue();
		return matcher.group(1);
	}

	private static String cookieOf(HttpResponse<String> response) {
		String setCookie = response.headers().firstValue("Set-Cookie").orElseThrow();
		assertThat(setCookie).startsWith(ParticipantCookie.NAME + "=");
		return setCookie.substring(0, setCookie.indexOf(';'));
	}

}
