package com.whattoeat.loadtest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import com.whattoeat.loadtest.Metrics.Kind;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * 서비스 API를 부르는 곳. 요청마다 걸린 시간을 종류별로 Metrics에 남긴다.
 *
 * <ul>
 * <li>참여자 쿠키는 직접 붙인다. 가상 참여자 수천 명이 HTTP 클라이언트 몇 개를 나눠 쓰므로, 클라이언트가 쿠키를 모아 두면 서로 섞인다.</li>
 * <li>HTTP/1.1로 보낸다. HTTP/2는 연결 하나에 여러 요청을 섞어 보내서, 가상 참여자 수천 명이 연결 몇 개를 나눠 쓰게 된다.
 * 실제로는 사람마다 자기 휴대폰에서 따로 연결하므로, 참여자마다 연결을 따로 쓰는 HTTP/1.1이 실제에 더 가깝다.</li>
 * <li>API 응답은 브라우저처럼 압축(gzip)해서 받는다. Caddy는 API 응답을 압축하고 SSE는 압축하지 않으므로(deploy/Caddyfile),
 * 압축하는 데 드는 서버 CPU까지 실제와 같게 잰다.</li>
 * </ul>
 */
final class Api implements AutoCloseable {

	static final String COOKIE_NAME = "wte_participant";

	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

	/** 서버가 보내는 JSON에는 부하 테스트가 쓰지 않는 칸이 많아서, 모르는 칸은 버린다. */
	final JsonMapper json = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

	final Metrics metrics;

	private final URI target;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	private final HttpClient[] clients;

	private final AtomicInteger nextClient = new AtomicInteger();

	Api(Options options, Metrics metrics) throws Exception {
		this.metrics = metrics;
		this.target = options.target();
		SSLContext ssl = options.insecure() ? trustEverything() : SSLContext.getDefault();
		this.clients = new HttpClient[options.clients()];
		for (int i = 0; i < clients.length; i++) {
			clients[i] = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(Duration.ofSeconds(10))
				.executor(executor)
				.sslContext(ssl)
				.build();
		}
	}

	/**
	 * 요청 하나의 결과. 연결부터 실패했으면 status가 0이다.
	 *
	 * @param sentAt 요청을 보낸 시각(System.nanoTime). 화면 갱신 시간은 이 시각부터 잰다
	 */
	record Response(int status, String body, HttpHeaders headers, long sentAt) {

		boolean ok() {
			return status >= 200 && status < 300;
		}

		boolean rejected() {
			return status >= 400 && status < 500;
		}

		/** 응답이 준 참여자 쿠키("wte_participant=값"). 없으면 null. */
		String participantCookie() {
			if (headers == null) {
				return null;
			}
			return headers.allValues("set-cookie")
				.stream()
				.filter(cookie -> cookie.startsWith(COOKIE_NAME + "="))
				.map(cookie -> cookie.contains(";") ? cookie.substring(0, cookie.indexOf(';')) : cookie)
				.findFirst()
				.orElse(null);
		}

	}

	/**
	 * 요청을 보내고 걸린 시간을 남긴다. 2xx는 걸린 시간, 4xx는 거절, 그 밖(5xx, 시간 초과, 연결 실패)은 에러로 센다.
	 *
	 * @param body JSON으로 바꿔 보낼 본문. 없으면 null
	 */
	Response send(Kind kind, String method, String path, String cookie, Object body) {
		HttpRequest.Builder request = HttpRequest.newBuilder(target.resolve(path))
			.timeout(REQUEST_TIMEOUT)
			.header("Accept", "application/json")
			.header("Accept-Encoding", "gzip");
		if (cookie != null) {
			request.header("Cookie", cookie);
		}
		if (body == null) {
			request.method(method, HttpRequest.BodyPublishers.noBody());
		}
		else {
			request.header("Content-Type", "application/json")
				.method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
		}
		long sentAt = System.nanoTime();
		try {
			HttpResponse<byte[]> response = client().send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
			long elapsed = System.nanoTime() - sentAt;
			Response result = new Response(response.statusCode(), decode(response), response.headers(), sentAt);
			if (result.ok()) {
				metrics.recordLatency(kind, elapsed);
			}
			else if (result.rejected()) {
				metrics.recordRejected(kind, result.status() + " " + errorCode(result.body()));
			}
			else {
				metrics.recordError(kind, "HTTP " + result.status());
			}
			return result;
		}
		catch (IOException e) {
			metrics.recordError(kind, e.getClass().getSimpleName());
			return new Response(0, null, null, sentAt);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new Response(0, null, null, sentAt);
		}
	}

	/** SSE 연결을 연다. 응답 머리(헤더)가 올 때까지 기다리고, 본문은 줄 단위로 흘려 받는다. */
	HttpResponse<Stream<String>> openStream(String path, String cookie) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(target.resolve(path))
			.timeout(REQUEST_TIMEOUT)
			.header("Accept", "text/event-stream")
			.header("Cookie", cookie)
			.GET()
			.build();
		return client().send(request, HttpResponse.BodyHandlers.ofLines());
	}

	/** 압축(gzip)해서 온 응답이면 풀어서 글자로 바꾼다. 작은 응답(에러 등)은 압축하지 않고 온다. */
	private static String decode(HttpResponse<byte[]> response) throws IOException {
		byte[] body = response.body();
		boolean gzip = response.headers()
			.firstValue("content-encoding")
			.map(encoding -> encoding.equalsIgnoreCase("gzip"))
			.orElse(false);
		if (gzip) {
			try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
				body = in.readAllBytes();
			}
		}
		return new String(body, StandardCharsets.UTF_8);
	}

	/** 서버의 에러 응답(ProblemDetail)에 붙은 code(예: MENU_HAS_JOINERS). 왜 거절됐는지 결과에 보여 준다. 없으면 빈 문자열. */
	private static String errorCode(String body) {
		String key = "\"code\":\"";
		int at = body == null ? -1 : body.indexOf(key);
		if (at < 0) {
			return "";
		}
		int start = at + key.length();
		int end = body.indexOf('"', start);
		return end < 0 ? "" : body.substring(start, end);
	}

	/** 클라이언트를 돌아가며 고른다. */
	private HttpClient client() {
		return clients[Math.floorMod(nextClient.getAndIncrement(), clients.length)];
	}

	@Override
	public void close() {
		for (HttpClient client : clients) {
			client.shutdownNow();
		}
		executor.shutdownNow();
	}

	/** 인증서를 검사하지 않는 설정. Caddy가 스스로 만든 localhost 인증서로 리허설할 때만 쓴다(--insecure). */
	private static SSLContext trustEverything() throws Exception {
		TrustManager trustAll = new X509TrustManager() {

			@Override
			public void checkClientTrusted(X509Certificate[] chain, String authType) {
			}

			@Override
			public void checkServerTrusted(X509Certificate[] chain, String authType) {
			}

			@Override
			public X509Certificate[] getAcceptedIssuers() {
				return new X509Certificate[0];
			}

		};
		SSLContext context = SSLContext.getInstance("TLS");
		context.init(null, new TrustManager[] { trustAll }, new SecureRandom());
		return context;
	}

}
