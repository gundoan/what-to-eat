package com.whattoeat.loadtest;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import com.whattoeat.loadtest.Metrics.Snapshot;

/**
 * ramp: 동시에 진행되는 방을 단계마다 늘리며(기본 10 → 20 → 40 → 80 → 160개), 응답 시간과 화면 갱신 시간이 어디서 기준을 넘는지 찾는다.
 *
 * <ul>
 * <li>방마다 가상 스레드 하나가 판을 쉬지 않고 이어서 한다(한 판이 끝나면 1~3초 쉬고 새 방을 만든다).</li>
 * <li>방을 늘린 직후에는 새 방들이 한꺼번에 만들어지고 들어오는 순간이라, 준비 시간(기본 30초)을 기다린 뒤 잰다.</li>
 * <li>화면 갱신이 너무 느려지거나(기본 p95 10초) 에러가 많아지면, 운영 서버를 더 괴롭히지 않도록 방을 더 늘리지 않고 멈춘다.</li>
 * <li>--flood-workers를 주면 그동안 한 곳에서 요청을 퍼붓는다({@link Flooder}). 퍼붓는 요청은 따로 세서 단계마다 한 줄로 보여 준다.</li>
 * </ul>
 */
final class RampScenario {

	/** 새 방들이 같은 순간에 시작하지 않도록 첫 판의 시작을 이 범위 안에서 흩는다. */
	private static final Duration START_SPREAD = Duration.ofSeconds(10);

	/** 에러가 버튼 요청의 이 비율(%) 이상이면 멈춘다. */
	private static final long STOP_ERROR_PERCENT = 5;

	private final Api api;

	private final Options options;

	private final Report report;

	private final List<RoomLoop> loops = new ArrayList<>();

	RampScenario(Api api, Options options, Report report) {
		this.api = api;
		this.options = options;
		this.report = report;
	}

	boolean run() throws Exception {
		List<Integer> steps = options.steps();
		boolean allPassed = true;
		Flooder flooder = options.floodWorkers() > 0 ? Flooder.start(options) : null;
		try {
			for (int i = 0; i < steps.size(); i++) {
				int rooms = steps.get(i);
				while (loops.size() < rooms) {
					loops.add(new RoomLoop());
				}
				System.out.printf("%n방 %d개로 늘렸다. %d초 기다린 뒤 %d초 동안 잰다.%n", rooms, options.warmup().toSeconds(),
						options.stepDuration().toSeconds());
				Thread.sleep(options.warmup());
				api.metrics.snapshot();
				if (flooder != null) {
					flooder.reset();
				}
				Instant started = Instant.now();
				Thread.sleep(options.stepDuration());
				Snapshot snapshot = api.metrics.snapshot();
				Instant ended = Instant.now();
				allPassed &= report.gameStep(i + 1, steps.size(), rooms, started, ended, snapshot);
				if (flooder != null) {
					flooder.printStep();
				}

				String stopReason = stopReason(snapshot);
				if (stopReason != null) {
					System.out.println("\n" + stopReason + " 방을 더 늘리지 않고 멈춘다.");
					allPassed = false;
					break;
				}
			}
		}
		finally {
			if (flooder != null) {
				flooder.stop();
			}
			stopAll();
		}
		return allPassed;
	}

	/** 더 늘리면 안 되는 이유. 괜찮으면 null. */
	private String stopReason(Snapshot s) {
		long limit = options.stopUpdateP95().toNanos();
		if (s.actions().count() == 0) {
			return "버튼 요청이 하나도 성공하지 못했다.";
		}
		if (s.updateAll().p95() > limit || s.actions().p95() > limit) {
			return "화면 갱신이나 버튼 요청의 p95가 " + options.stopUpdateP95().toSeconds() + "초를 넘었다.";
		}
		long attempted = s.actions().count() + s.totalErrors();
		if (s.totalErrors() * 100 >= attempted * STOP_ERROR_PERCENT) {
			return "에러가 버튼 요청의 " + STOP_ERROR_PERCENT + "%를 넘었다.";
		}
		return null;
	}

	/**
	 * 모든 방에 하던 판까지만 하고 멈추라고 알린 뒤 기다린다. 판은 시간 제한(5분)이 있어서 기다림도 그 안에 끝난다.
	 * 마무리하는 동안의 값은 결과에 넣지 않는다.
	 */
	private void stopAll() throws InterruptedException {
		System.out.println("\n하던 판을 마무리하는 중...");
		loops.forEach(RoomLoop::stop);
		for (RoomLoop loop : loops) {
			loop.join();
		}
	}

	/** 방 하나에서 판을 계속 이어서 하는 가상 스레드. */
	private final class RoomLoop {

		private volatile boolean stopping;

		private final Thread thread;

		RoomLoop() {
			thread = Thread.ofVirtual().name("room-loop").start(this::run);
		}

		private void run() {
			ThreadLocalRandom random = ThreadLocalRandom.current();
			try {
				Thread.sleep(random.nextLong(START_SPREAD.toMillis() + 1));
				while (!stopping) {
					RoomGame game = new RoomGame(api, options, options.roomSize());
					api.metrics.recordGame(game.play(OneGameScenario.GAME_TIMEOUT));
					Thread.sleep(1000 + random.nextLong(2001));
				}
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}

		void stop() {
			stopping = true;
		}

		void join() throws InterruptedException {
			thread.join();
		}

	}

}
