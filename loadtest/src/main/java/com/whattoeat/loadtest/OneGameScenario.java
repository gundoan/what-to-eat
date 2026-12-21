package com.whattoeat.loadtest;

import java.time.Duration;
import java.time.Instant;

import com.whattoeat.loadtest.Metrics.Snapshot;

/**
 * one-game: 방 하나가 처음부터 결과까지 한 판을 한다. 부하를 크게 걸기 전에 프로그램이 제대로 도는지 확인할 때 쓴다.
 * 요청 종류마다 걸린 시간도 따로 보여 준다.
 */
final class OneGameScenario {

	/** 한 판에 줄 시간. 단계 시간은 기본값(5분)이라, 모두 버튼을 누르면 몇십 초 안에 끝난다. */
	static final Duration GAME_TIMEOUT = Duration.ofMinutes(5);

	private final Api api;

	private final Options options;

	private final Report report;

	OneGameScenario(Api api, Options options, Report report) {
		this.api = api;
		this.options = options;
		this.report = report;
	}

	boolean run() {
		api.metrics.snapshot();
		Instant started = Instant.now();
		RoomGame game = new RoomGame(api, options, options.roomSize());
		boolean finished = game.play(GAME_TIMEOUT);
		api.metrics.recordGame(finished);
		Instant ended = Instant.now();

		View.Result result = game.result();
		System.out.printf("%n판 %s (%.0f초) · 결과: %s%n", finished ? "완료" : "실패",
				Duration.between(started, ended).toMillis() / 1000.0,
				result == null ? "없음" : result.name() + " (" + result.reason() + ")");
		Snapshot snapshot = api.metrics.snapshot();
		boolean passed = report.gameStep(1, 1, 1, started, ended, snapshot);
		report.printRequests(snapshot);
		return passed;
	}

}
