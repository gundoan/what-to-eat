package com.whattoeat.room.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 테스트에서 SSE 연결을 열어두고 줄 단위로 읽는 도구.
 * SSE는 "event:이름" 줄과 "data:내용" 줄이 오고 빈 줄로 이벤트가 끝난다. 이름으로 골라 읽으므로 하트비트("ping")는 건너뛴다.
 */
public final class SseTestConnection implements AutoCloseable {

	private final Stream<String> lines;

	private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();

	private final Thread reader;

	/** 지금 읽고 있는 이벤트의 이름. 이벤트 중간에서 기다리기를 멈춰도 다음에 이어 읽을 수 있게 남겨 둔다 */
	private String currentEvent;

	private SseTestConnection(Stream<String> lines) {
		this.lines = lines;
		this.reader = Thread.ofVirtual().start(() -> {
			try {
				lines.forEach(queue::add);
			}
			catch (RuntimeException e) {
				// 테스트가 끝나 연결을 닫으면 읽기가 중단되며 예외가 난다. 정상이다.
			}
		});
	}

	static SseTestConnection open(HttpClient http, URI uri, String cookie) throws Exception {
		return open(http, HttpRequest.newBuilder(uri).header("Cookie", cookie));
	}

	/**
	 * 앞단(Caddy)이 손님 IP를 X-Forwarded-For에 적어 보내는 것처럼 연다. 테스트는 서버에 127.0.0.1에서 직접 보내므로,
	 * 서버는 이 테스트를 앞단으로 믿고 헤더에 적은 IP를 손님 IP로 쓴다.
	 */
	public static SseTestConnection open(HttpClient http, URI uri, String cookie, String forwardedFor) throws Exception {
		return open(http, HttpRequest.newBuilder(uri).header("Cookie", cookie).header("X-Forwarded-For", forwardedFor));
	}

	private static SseTestConnection open(HttpClient http, HttpRequest.Builder request) throws Exception {
		HttpResponse<Stream<String>> response = http.send(request.header("Accept", "text/event-stream").GET().build(),
				HttpResponse.BodyHandlers.ofLines());
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("text/event-stream"));
		return new SseTestConnection(response.body());
	}

	/** 원하는 이름의 이벤트가 올 때까지 기다렸다가 data 부분을 돌려준다. */
	public String nextEventData(String eventName, Duration timeout) throws InterruptedException {
		return pollEventData(eventName, timeout).orElseThrow(
				() -> new AssertionError("'" + eventName + "' 이벤트를 " + timeout.toSeconds() + "초 안에 받지 못했다"));
	}

	/** nextEventData와 같지만, 시간 안에 오지 않으면 실패하지 않고 빈 값을 돌려준다. 읽던 이벤트는 다음 호출에서 이어 읽는다. */
	Optional<String> pollEventData(String eventName, Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (true) {
			long remaining = deadline - System.nanoTime();
			String line = queue.poll(Math.max(remaining, 0), TimeUnit.NANOSECONDS);
			if (line == null) {
				return Optional.empty();
			}
			if (line.startsWith("event:")) {
				currentEvent = line.substring("event:".length()).trim();
			}
			else if (line.startsWith("data:") && eventName.equals(currentEvent)) {
				String data = line.substring("data:".length());
				// 브라우저처럼, 콜론 바로 뒤의 공백 한 칸은 내용이 아니다(SSE 규칙).
				return Optional.of(data.startsWith(" ") ? data.substring(1) : data);
			}
			else if (line.isEmpty()) {
				currentEvent = null;
			}
		}
	}

	/** 서버가 연결을 끝낼 때까지 기다린다. 시간 안에 끝나면 true다. */
	boolean awaitEnd(Duration timeout) throws InterruptedException {
		return reader.join(timeout);
	}

	@Override
	public void close() {
		lines.close();
		reader.interrupt();
	}

}
