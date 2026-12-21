package com.whattoeat.loadtest;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import com.sun.management.OperatingSystemMXBean;

/**
 * 부하 테스트에서 재는 값들. 가상 참여자 수천 명이 동시에 기록한다.
 * 단계가 끝날 때 snapshot()으로 그동안 모인 값을 꺼내고 비운다. 그래서 단계마다 따로 잰 값이 된다.
 */
final class Metrics {

	/** 요청 종류. 걸린 시간과 거절, 에러를 종류별로 센다. */
	enum Kind {

		CREATE_ROOM("방 만들기"), JOIN("참여"), FIRST_EVENT("방 화면 연결"), START("시작"), PROPOSE("제안"), ALL_GOOD("다 좋음"),
		MERGE_INTO("이 메뉴로 하기"), MERGE_DONE("정리 끝냄"), BALLOT("투표"), PICK("메뉴 정하기");

		final String label;

		Kind(String label) {
			this.label = label;
		}

		/** 방에 들어온 뒤 버튼을 눌러 방 상태를 바꾸는 요청인지. "요청 응답 시간"은 이것들로 잰다. */
		boolean isAction() {
			return ordinal() >= START.ordinal();
		}

	}

	private final Map<Kind, Recorder> latency = new EnumMap<>(Kind.class);

	private final Map<Kind, LongAdder> rejected = new EnumMap<>(Kind.class);

	private final Map<Kind, LongAdder> errors = new EnumMap<>(Kind.class);

	/** 버튼 요청(Kind.isAction)의 응답 시간을 종류와 상관없이 모은 것. */
	private final Recorder actions = new Recorder();

	/** 한 사람의 행동이 방의 다른 한 사람 화면에 도착하기까지 걸린 시간. 받는 사람마다 하나씩 남는다. */
	private final Recorder updateEach = new Recorder();

	/** 한 사람의 행동이 방의 다른 사람 모두에게 도착하기까지 걸린 시간(가장 늦게 받은 사람 기준). 행동마다 하나씩 남는다. */
	private final Recorder updateAll = new Recorder();

	/** 같은 연결에서 하트비트(ping)가 온 간격. 서버는 10초마다 보낸다. 길어지면 서버가 보내는 일이 밀린 것이다. */
	private final Recorder heartbeatGap = new Recorder();

	/** 끝까지 받지 못한 화면 갱신 수(받아야 할 사람 기준). 연결이 끊겼거나 서버가 보내지 못한 것이다. */
	private final LongAdder missedUpdates = new LongAdder();

	private final LongAdder gamesFinished = new LongAdder();

	private final LongAdder gamesFailed = new LongAdder();

	private final LongAdder sseEvents = new LongAdder();

	/** 부하 테스트가 닫지 않았는데 끊긴 SSE 연결 수. */
	private final LongAdder streamErrors = new LongAdder();

	/** 에러 이유별 수. 무엇이 실패했는지 결과에 몇 개만 보여 준다. */
	private final Map<String, LongAdder> errorReasons = new ConcurrentHashMap<>();

	/**
	 * 부하를 보내는 컴퓨터의 CPU 사용률(%)을 1초마다 잰 값. 이 값이 높으면 잰 시간에 서버가 아니라
	 * 부하를 보내는 쪽이 느려진 몫이 섞인다. 그래서 결과마다 같이 보여 준다.
	 */
	private final Recorder generatorCpu = new Recorder();

	/** 지금 열려 있는 SSE 연결 수. 단계마다 비우지 않는다. */
	final AtomicInteger openStreams = new AtomicInteger();

	private long windowStart = System.nanoTime();

	Metrics() {
		for (Kind kind : Kind.values()) {
			latency.put(kind, new Recorder());
			rejected.put(kind, new LongAdder());
			errors.put(kind, new LongAdder());
		}
	}

	/** 2xx로 끝난 요청의 응답 시간. */
	void recordLatency(Kind kind, long nanos) {
		latency.get(kind).record(nanos);
		if (kind.isAction()) {
			actions.record(nanos);
		}
	}

	/**
	 * 4xx로 거절된 요청. 고르는 사이에 다른 사람이 내 메뉴로 옮겨 온 경우처럼, 서비스 규칙대로 거절한 것이라 에러와 따로 센다.
	 *
	 * @param reason 상태 코드와 서버가 준 에러 코드(예: "409 MENU_HAS_JOINERS")
	 */
	void recordRejected(Kind kind, String reason) {
		rejected.get(kind).increment();
		errorReasons.computeIfAbsent(kind.label + " 거절 " + reason, key -> new LongAdder()).increment();
	}

	/** 5xx, 시간 초과, 연결 실패처럼 서버가 제대로 답하지 못한 요청. */
	void recordError(Kind kind, String reason) {
		errors.get(kind).increment();
		errorReasons.computeIfAbsent(kind.label + " 에러 " + reason, key -> new LongAdder()).increment();
	}

	void recordUpdateEach(long nanos) {
		updateEach.record(nanos);
	}

	void recordUpdateAll(long nanos) {
		updateAll.record(nanos);
	}

	void recordHeartbeatGap(long nanos) {
		heartbeatGap.record(nanos);
	}

	void recordMissedUpdates(int count) {
		missedUpdates.add(count);
	}

	void recordGame(boolean finished) {
		(finished ? gamesFinished : gamesFailed).increment();
	}

	void recordSseEvent() {
		sseEvents.increment();
	}

	void recordStreamError(String reason) {
		streamErrors.increment();
		errorReasons.computeIfAbsent("SSE 끊김 " + reason, key -> new LongAdder()).increment();
	}

	/** 부하를 보내는 컴퓨터의 CPU 사용률을 1초마다 재기 시작한다. 프로그램이 끝나면 같이 멈춘다. */
	void startCpuSampler() {
		OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
		Thread.ofPlatform().daemon().name("cpu-sampler").start(() -> {
			while (true) {
				try {
					Thread.sleep(1000);
				}
				catch (InterruptedException e) {
					return;
				}
				double load = os.getCpuLoad();
				if (load >= 0) {
					generatorCpu.record(Math.round(load * 100));
				}
			}
		});
	}

	/** 지난번 snapshot() 뒤로 모인 값을 꺼내고 비운다. */
	synchronized Snapshot snapshot() {
		long now = System.nanoTime();
		double seconds = (now - windowStart) / 1e9;
		windowStart = now;
		Map<Kind, Summary> latencies = new EnumMap<>(Kind.class);
		Map<Kind, Long> rejects = new EnumMap<>(Kind.class);
		Map<Kind, Long> errorCounts = new EnumMap<>(Kind.class);
		for (Kind kind : Kind.values()) {
			latencies.put(kind, latency.get(kind).drain());
			rejects.put(kind, rejected.get(kind).sumThenReset());
			errorCounts.put(kind, errors.get(kind).sumThenReset());
		}
		Map<String, Long> reasons = new LinkedHashMap<>();
		errorReasons.entrySet()
			.stream()
			.map(e -> Map.entry(e.getKey(), e.getValue().sumThenReset()))
			.filter(e -> e.getValue() > 0)
			.sorted(Map.Entry.<String, Long>comparingByValue().reversed())
			.forEach(e -> reasons.put(e.getKey(), e.getValue()));
		return new Snapshot(seconds, latencies, rejects, errorCounts, actions.drain(), updateEach.drain(),
				updateAll.drain(), heartbeatGap.drain(), missedUpdates.sumThenReset(), gamesFinished.sumThenReset(),
				gamesFailed.sumThenReset(), sseEvents.sumThenReset(), streamErrors.sumThenReset(), openStreams.get(),
				generatorCpu.drain(), reasons);
	}

	/**
	 * 한 단계 동안 모인 값.
	 *
	 * @param generatorCpu 부하를 보내는 컴퓨터의 CPU 사용률. 이것만 나노초가 아니라 %다
	 */
	record Snapshot(double seconds, Map<Kind, Summary> latency, Map<Kind, Long> rejected, Map<Kind, Long> errors,
			Summary actions, Summary updateEach, Summary updateAll, Summary heartbeatGap, long missedUpdates,
			long gamesFinished, long gamesFailed, long sseEvents, long streamErrors, int openStreams,
			Summary generatorCpu, Map<String, Long> errorReasons) {

		long totalErrors() {
			return errors.values().stream().mapToLong(Long::longValue).sum();
		}

		long totalRejected() {
			return rejected.values().stream().mapToLong(Long::longValue).sum();
		}

	}

	/**
	 * 걸린 시간(나노초)을 모아 두었다가 백분위수를 구한다. 값을 모두 남겼다가 정렬하는 가장 단순한 방법이다.
	 * 한 단계에 수십만 개 정도라 메모리와 정렬 시간이 문제 되지 않는다.
	 */
	static final class Recorder {

		private long[] values = new long[1024];

		private int size;

		synchronized void record(long nanos) {
			if (size == values.length) {
				values = Arrays.copyOf(values, size * 2);
			}
			values[size++] = Math.max(0, nanos);
		}

		/** 모인 값을 요약해서 돌려주고 비운다. */
		synchronized Summary drain() {
			long[] copy = Arrays.copyOf(values, size);
			values = new long[1024];
			size = 0;
			return Summary.of(copy);
		}

	}

	/**
	 * 걸린 시간의 요약. p95는 "100번 중 95번은 이보다 빨랐다"는 뜻이다. 평균은 드물게 아주 느린 요청을 가려서 쓰지 않는다.
	 *
	 * @param count 값의 수
	 */
	record Summary(int count, long p50, long p95, long p99, long max) {

		static Summary of(long[] values) {
			if (values.length == 0) {
				return new Summary(0, 0, 0, 0, 0);
			}
			Arrays.sort(values);
			return new Summary(values.length, percentile(values, 50), percentile(values, 95), percentile(values, 99),
					values[values.length - 1]);
		}

		/** 순위로 고르는 방법(nearest-rank): 작은 것부터 세어 p% 자리에 있는 값. */
		private static long percentile(long[] sorted, int p) {
			int rank = (int) Math.ceil(p / 100.0 * sorted.length);
			return sorted[Math.max(0, rank - 1)];
		}

		static double millis(long nanos) {
			return nanos / 1_000_000.0;
		}

	}

}
