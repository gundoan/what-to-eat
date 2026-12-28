package com.whattoeat.loadtest;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 명령줄 옵션. 주지 않은 값은 시나리오마다 정한 기본값을 쓴다. 쓰는 예는 loadtest/README.md에 있다.
 *
 * @param scenario 무엇을 잴지(one-game, ramp, idle)
 * @param target 부하를 보낼 서비스 주소(예: https://localhost). 깃에 올리는 문서에는 실제 서버 주소를 적지 않는다
 * @param roomSize 방 하나의 인원(방장 포함). 서비스의 정원은 50명이다
 * @param steps ramp는 단계마다 동시에 진행할 방 수, idle은 단계마다 열어 둘 연결 수
 * @param stepDuration ramp에서 한 단계를 재는 시간
 * @param warmup ramp에서 방 수를 늘린 뒤 재기 전에 기다리는 시간. 새 방들이 한꺼번에 시작하는 순간을 빼고 재기 위해서다
 * @param hold idle에서 연결 수를 늘린 뒤 지켜보는 시간
 * @param thinkMin 가상 참여자가 버튼을 누르기 전에 생각하는 시간의 최소
 * @param thinkMax 생각하는 시간의 최대. 최소와 최대 사이에서 매번 무작위로 고른다
 * @param clients HTTP 클라이언트 수. 클라이언트마다 네트워크를 읽는 스레드가 하나뿐이라, 연결이 많으면 여러 클라이언트에 나눠 맡긴다
 * @param insecure 서버 인증서를 검사하지 않는다. 로컬 리허설(Caddy가 스스로 만든 localhost 인증서)에서만 쓴다
 * @param stopUpdateP95 ramp에서 화면 갱신 p95가 이보다 길어지면 방을 더 늘리지 않고 멈춘다
 * @param outDir 결과 CSV를 남길 폴더
 * @param fakeIps 방마다 다른 곳(IP)에서 보내는 것처럼 X-Forwarded-For를 붙인다. 앞단(Caddy)이 이 헤더를 믿게 바꾼 실험에서만 효과가 있다.
 * 실제 서버의 Caddy는 손님이 보낸 이 헤더를 무시한다(loadtest/README.md의 "요청 수 제한 실험")
 * @param floodWorkers ramp를 도는 동안 한 곳(IP 하나)에서 요청을 쉬지 않고 퍼붓는 스레드 수. 0이면 퍼붓지 않는다
 */
record Options(Scenario scenario, URI target, int roomSize, List<Integer> steps, Duration stepDuration,
		Duration warmup, Duration hold, Duration thinkMin, Duration thinkMax, int clients, boolean insecure,
		Duration stopUpdateP95, Path outDir, boolean fakeIps, int floodWorkers) {

	enum Scenario {

		/** 방 하나가 처음부터 결과까지 한 판을 한다. 프로그램이 제대로 도는지 확인할 때 쓴다. */
		ONE_GAME,

		/** 동시에 진행되는 방을 단계마다 늘리며, 응답 시간과 화면 갱신 시간이 어디서 기준을 넘는지 찾는다. */
		RAMP,

		/** 방 화면만 열어 둔 연결(SSE)을 단계마다 늘리며, 서버가 연결을 몇 개까지 버티는지 본다. */
		IDLE

	}

	static Options parse(String[] args) {
		Map<String, String> values = new HashMap<>();
		boolean insecure = false;
		boolean fakeIps = false;
		for (int i = 0; i < args.length; i++) {
			String arg = args[i];
			if (arg.equals("--insecure")) {
				insecure = true;
				continue;
			}
			if (arg.equals("--fake-ips")) {
				fakeIps = true;
				continue;
			}
			if (!arg.startsWith("--") || i + 1 >= args.length) {
				throw new IllegalArgumentException("옵션은 '--이름 값'으로 적는다: " + arg);
			}
			values.put(arg.substring(2), args[++i]);
		}

		String target = values.remove("target");
		if (target == null) {
			throw new IllegalArgumentException("서비스 주소가 필요하다. 예: --target https://localhost");
		}
		Scenario scenario = Scenario
			.valueOf(values.getOrDefault("scenario", "one-game").toUpperCase(Locale.ROOT).replace('-', '_'));
		values.remove("scenario");

		int roomSize = Integer.parseInt(remove(values, "room-size", scenario == Scenario.RAMP ? "10" : "50"));
		if (roomSize < 2 || roomSize > 50) {
			throw new IllegalArgumentException("방 인원은 2~50명이다: " + roomSize);
		}
		String defaultSteps = switch (scenario) {
			case ONE_GAME -> "1";
			case RAMP -> "10,20,40,80,160";
			case IDLE -> "500,1000,2000,4000";
		};
		List<Integer> steps = Arrays.stream(remove(values, "steps", defaultSteps).split(","))
			.map(String::strip)
			.map(Integer::parseInt)
			.toList();
		for (int i = 0; i < steps.size(); i++) {
			if (steps.get(i) <= 0 || (i > 0 && steps.get(i) <= steps.get(i - 1))) {
				throw new IllegalArgumentException("단계 값은 0보다 크고 점점 커져야 한다(줄이지 않는다): " + steps);
			}
		}
		String[] think = remove(values, "think-ms", "1000-5000").split("-");
		int floodWorkers = Integer.parseInt(remove(values, "flood-workers", "0"));
		if (floodWorkers < 0 || (floodWorkers > 0 && scenario != Scenario.RAMP)) {
			throw new IllegalArgumentException("퍼붓기(--flood-workers)는 ramp에서만, 0 이상으로 쓴다: " + floodWorkers);
		}

		Options options = new Options(scenario, URI.create(target), roomSize, steps,
				seconds(remove(values, "step-seconds", "180")), seconds(remove(values, "warmup-seconds", "30")),
				seconds(remove(values, "hold-seconds", "60")), Duration.ofMillis(Long.parseLong(think[0].strip())),
				Duration.ofMillis(Long.parseLong(think[1].strip())), Integer.parseInt(remove(values, "clients", "8")),
				insecure, Duration.ofMillis(Long.parseLong(remove(values, "stop-update-p95-ms", "10000"))),
				Path.of(remove(values, "out", "results")), fakeIps, floodWorkers);
		if (!values.isEmpty()) {
			throw new IllegalArgumentException("모르는 옵션: " + values.keySet());
		}
		return options;
	}

	private static String remove(Map<String, String> values, String name, String defaultValue) {
		String value = values.remove(name);
		return value == null ? defaultValue : value;
	}

	private static Duration seconds(String value) {
		return Duration.ofSeconds(Long.parseLong(value));
	}

}
