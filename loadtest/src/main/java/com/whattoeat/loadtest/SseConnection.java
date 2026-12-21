package com.whattoeat.loadtest;

import java.net.http.HttpResponse;
import java.util.Iterator;
import java.util.stream.Stream;

/**
 * 방 화면의 SSE 연결 하나. 서버가 보내는 줄을 읽어 이벤트(이름 + 데이터)로 묶고, 이벤트마다 listener를 부른다.
 *
 * <p>
 * SSE는 "event:이름", "data:내용" 줄 뒤에 빈 줄이 오면 이벤트 하나가 끝난다.
 * 읽기는 연결마다 가상 스레드 하나가 맡는다. 가상 스레드는 가벼워서 연결 수천 개가 각자 기다려도 된다.
 * </p>
 */
final class SseConnection implements AutoCloseable {

	interface Listener {

		/** @param receivedAt 이벤트의 마지막 줄(빈 줄)을 읽은 시각(System.nanoTime) */
		void onEvent(String name, String data, long receivedAt);

	}

	private final Stream<String> lines;

	private final Metrics metrics;

	private volatile boolean closed;

	private SseConnection(Stream<String> lines, Metrics metrics) {
		this.lines = lines;
		this.metrics = metrics;
	}

	/** 연결을 열고 읽기를 시작한다. 서버가 200이 아닌 응답을 주면 예외를 던진다. */
	static SseConnection open(Api api, String path, String cookie, Listener listener) throws Exception {
		HttpResponse<Stream<String>> response = api.openStream(path, cookie);
		if (response.statusCode() != 200) {
			response.body().close();
			throw new IllegalStateException("HTTP " + response.statusCode());
		}
		SseConnection connection = new SseConnection(response.body(), api.metrics);
		api.metrics.openStreams.incrementAndGet();
		Thread.ofVirtual().name("sse-reader").start(() -> connection.read(listener));
		return connection;
	}

	private void read(Listener listener) {
		String event = "message";
		StringBuilder data = new StringBuilder();
		try {
			Iterator<String> iterator = lines.iterator();
			while (iterator.hasNext()) {
				String line = iterator.next();
				if (line.isEmpty()) {
					if (!data.isEmpty()) {
						listener.onEvent(event, data.toString(), System.nanoTime());
					}
					event = "message";
					data.setLength(0);
				}
				else if (line.startsWith("event:")) {
					event = line.substring("event:".length()).strip();
				}
				else if (line.startsWith("data:")) {
					if (!data.isEmpty()) {
						data.append('\n');
					}
					String value = line.substring("data:".length());
					data.append(value.startsWith(" ") ? value.substring(1) : value);
				}
			}
			if (!closed) {
				metrics.recordStreamError("서버가 연결을 닫음");
			}
		}
		catch (RuntimeException e) {
			if (!closed) {
				metrics.recordStreamError(e.getClass().getSimpleName());
			}
		}
		finally {
			metrics.openStreams.decrementAndGet();
		}
	}

	@Override
	public void close() {
		closed = true;
		lines.close();
	}

}
