package com.whattoeat.loadtest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;

import com.whattoeat.loadtest.Metrics.Kind;
import com.whattoeat.loadtest.Metrics.Snapshot;
import com.whattoeat.loadtest.Metrics.Summary;

/**
 * 단계마다 결과를 화면에 보여 주고 CSV로 남긴다. CSV의 시각은 UTC라서, 서버에서 같은 시간에 잰 CPU와 메모리(server-stats.sh)와 맞춰 볼 수 있다.
 *
 * <p>
 * 통과 기준: 화면 갱신(방 전체) p95 1초 이하, 버튼 요청 p95 0.5초 이하, 에러와 받지 못한 갱신과 실패한 판이 0.
 * 이유는 docs/decisions.md 79번에 있다.
 * </p>
 */
final class Report {

	static final Duration UPDATE_ALL_P95_LIMIT = Duration.ofSeconds(1);

	static final Duration ACTION_P95_LIMIT = Duration.ofMillis(500);

	private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
		.withZone(ZoneOffset.UTC);

	private static final String GAME_HEADER = String.join(",", "step", "rooms", "room_size", "connections",
			"started_utc", "ended_utc", "seconds", "actions", "actions_per_sec", "games_finished", "games_failed",
			"action_p50_ms", "action_p95_ms", "action_p99_ms", "action_max_ms", "update_each_p50_ms",
			"update_each_p95_ms", "update_each_p99_ms", "update_all_p50_ms", "update_all_p95_ms", "update_all_p99_ms",
			"update_all_max_ms", "rejected", "errors", "missed_updates", "stream_errors", "sse_events_per_sec",
			"generator_cpu_p50", "generator_cpu_p95", "generator_cpu_max", "passed");

	private static final String IDLE_HEADER = String.join(",", "step", "rooms", "room_size", "target_connections",
			"open_streams", "started_utc", "ended_utc", "seconds", "join_p50_ms", "join_p95_ms", "join_p99_ms",
			"first_event_p50_ms", "first_event_p95_ms", "first_event_p99_ms", "heartbeat_gap_p50_s",
			"heartbeat_gap_p95_s", "heartbeat_gap_p99_s", "heartbeat_gap_max_s", "errors", "stream_errors",
			"generator_cpu_p50", "generator_cpu_p95", "generator_cpu_max");

	/**
	 * 부하를 보내는 쪽 CPU의 p95가 이 값(%)을 넘으면 결과를 그대로 믿기 어렵다고 알린다.
	 * 잠깐 튀는 것(연결을 한꺼번에 열 때 등)은 괜찮아서 가장 높은 값이 아니라 p95로 본다.
	 */
	private static final long GENERATOR_CPU_WARN = 90;

	private final Options options;

	private final Path summaryCsv;

	private final Path requestsCsv;

	Report(Options options) {
		this.options = options;
		String name = options.scenario().name().toLowerCase(Locale.ROOT).replace('_', '-') + "-"
				+ FILE_TIME.format(Instant.now());
		this.summaryCsv = options.outDir().resolve(name + ".csv");
		this.requestsCsv = options.outDir().resolve(name + "-requests.csv");
		try {
			Files.createDirectories(options.outDir());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		append(summaryCsv, options.scenario() == Options.Scenario.IDLE ? IDLE_HEADER : GAME_HEADER);
		append(requestsCsv, "step,kind,count,p50_ms,p95_ms,p99_ms,max_ms,rejected,errors");
	}

	/**
	 * 판을 진행한 단계(one-game, ramp)의 결과.
	 *
	 * @return 통과 기준을 지켰으면 true
	 */
	boolean gameStep(int step, int stepCount, int rooms, Instant started, Instant ended, Snapshot s) {
		int connections = rooms * options.roomSize();
		boolean passed = s.updateAll().p95() <= UPDATE_ALL_P95_LIMIT.toNanos()
				&& s.actions().p95() <= ACTION_P95_LIMIT.toNanos() && s.totalErrors() == 0 && s.missedUpdates() == 0
				&& s.gamesFailed() == 0;
		System.out.printf(Locale.ROOT, "%n[단계 %d/%d] 방 %d개 × %d명 = 연결 %,d개 · %.0f초 · %s%n", step, stepCount, rooms,
				options.roomSize(), connections, s.seconds(), passed ? "통과" : "기준 넘음");
		System.out.printf(Locale.ROOT, "  버튼 요청  %,d건 (%.1f건/초)  %s%n", s.actions().count(),
				s.actions().count() / s.seconds(), percentiles(s.actions()));
		System.out.printf(Locale.ROOT, "  화면 갱신  한 사람 %s%n", percentiles(s.updateEach()));
		System.out.printf(Locale.ROOT, "             방 전체 %s%n", percentiles(s.updateAll()));
		System.out.printf(Locale.ROOT,
				"  판 완료 %,d · 실패 %,d · 거절 %,d · 에러 %,d · 못 받은 갱신 %,d · SSE 끊김 %,d · SSE 받음 %,.0f건/초%n",
				s.gamesFinished(), s.gamesFailed(), s.totalRejected(), s.totalErrors(), s.missedUpdates(),
				s.streamErrors(), s.sseEvents() / s.seconds());
		printGeneratorCpu(s);
		printReasons(s);
		append(summaryCsv,
				csv(step, rooms, options.roomSize(), connections, started, ended, f1(s.seconds()), s.actions().count(),
						f1(s.actions().count() / s.seconds()), s.gamesFinished(), s.gamesFailed(),
						ms(s.actions().p50()), ms(s.actions().p95()), ms(s.actions().p99()), ms(s.actions().max()),
						ms(s.updateEach().p50()), ms(s.updateEach().p95()), ms(s.updateEach().p99()),
						ms(s.updateAll().p50()), ms(s.updateAll().p95()), ms(s.updateAll().p99()),
						ms(s.updateAll().max()), s.totalRejected(), s.totalErrors(), s.missedUpdates(),
						s.streamErrors(), f1(s.sseEvents() / s.seconds()), s.generatorCpu().p50(),
						s.generatorCpu().p95(), s.generatorCpu().max(), passed));
		appendRequests(step, s);
		return passed;
	}

	/** 연결만 열어 둔 단계(idle)의 결과. */
	void idleStep(int step, int stepCount, int rooms, int targetConnections, Instant started, Instant ended,
			Snapshot s) {
		Summary join = s.latency().get(Kind.JOIN);
		Summary firstEvent = s.latency().get(Kind.FIRST_EVENT);
		System.out.printf(Locale.ROOT, "%n[단계 %d/%d] 연결 목표 %,d개 · 열려 있음 %,d개 · 방 %d개 × %d명 · %.0f초%n", step,
				stepCount, targetConnections, s.openStreams(), rooms, options.roomSize(), s.seconds());
		System.out.printf(Locale.ROOT, "  참여       %s%n", percentiles(join));
		System.out.printf(Locale.ROOT, "  방 화면 연결 %s%n", percentiles(firstEvent));
		Summary gap = s.heartbeatGap();
		System.out.printf(Locale.ROOT, "  하트비트 간격 p50 %.1f초 · p95 %.1f초 · p99 %.1f초 · 가장 긺 %.1f초 (서버는 10초마다 보냄)%n",
				seconds(gap.p50()), seconds(gap.p95()), seconds(gap.p99()), seconds(gap.max()));
		System.out.printf(Locale.ROOT, "  에러 %,d · SSE 끊김 %,d%n", s.totalErrors(), s.streamErrors());
		printGeneratorCpu(s);
		printReasons(s);
		append(summaryCsv,
				csv(step, rooms, options.roomSize(), targetConnections, s.openStreams(), started, ended,
						f1(s.seconds()), ms(join.p50()), ms(join.p95()), ms(join.p99()), ms(firstEvent.p50()),
						ms(firstEvent.p95()), ms(firstEvent.p99()), f1(seconds(gap.p50())), f1(seconds(gap.p95())),
						f1(seconds(gap.p99())), f1(seconds(gap.max())), s.totalErrors(), s.streamErrors(),
						s.generatorCpu().p50(), s.generatorCpu().p95(), s.generatorCpu().max()));
		appendRequests(step, s);
	}

	/** 한 판 확인(one-game)의 요청 종류별 결과. */
	void printRequests(Snapshot s) {
		System.out.println("  요청 종류별 (2xx만)");
		for (Kind kind : Kind.values()) {
			Summary summary = s.latency().get(kind);
			if (summary.count() > 0 || s.rejected().get(kind) > 0 || s.errors().get(kind) > 0) {
				System.out.printf(Locale.ROOT, "    %-10s %,5d건  %s · 거절 %d · 에러 %d%n", kind.label, summary.count(),
						percentiles(summary), s.rejected().get(kind), s.errors().get(kind));
			}
		}
	}

	void done() {
		System.out.printf("%n결과 파일: %s%n          %s%n", summaryCsv.toAbsolutePath(), requestsCsv.toAbsolutePath());
	}

	private void appendRequests(int step, Snapshot s) {
		for (Kind kind : Kind.values()) {
			Summary summary = s.latency().get(kind);
			append(requestsCsv, csv(step, kind.name(), summary.count(), ms(summary.p50()), ms(summary.p95()),
					ms(summary.p99()), ms(summary.max()), s.rejected().get(kind), s.errors().get(kind)));
		}
	}

	private static void printGeneratorCpu(Snapshot s) {
		Summary cpu = s.generatorCpu();
		if (cpu.count() == 0) {
			return;
		}
		System.out.printf(Locale.ROOT, "  부하 보내는 쪽 CPU p50 %d%% · p95 %d%% · 가장 높음 %d%%%n", cpu.p50(), cpu.p95(),
				cpu.max());
		if (cpu.p95() >= GENERATOR_CPU_WARN) {
			System.out.println("  주의: 부하를 보내는 쪽 CPU의 p95가 " + GENERATOR_CPU_WARN
					+ "%를 넘었다. 잰 시간에 부하 보내는 쪽이 느려진 몫이 섞였을 수 있다.");
		}
	}

	private static void printReasons(Snapshot s) {
		if (s.errorReasons().isEmpty()) {
			return;
		}
		String top = s.errorReasons()
			.entrySet()
			.stream()
			.limit(5)
			.map(e -> e.getKey() + " (" + e.getValue() + ")")
			.collect(Collectors.joining(", "));
		System.out.println("  많이 나온 거절·에러: " + top);
	}

	private static String percentiles(Summary s) {
		if (s.count() == 0) {
			return "(없음)";
		}
		return String.format(Locale.ROOT, "p50 %s · p95 %s · p99 %s · 가장 긺 %s", human(s.p50()), human(s.p95()),
				human(s.p99()), human(s.max()));
	}

	private static String human(long nanos) {
		double millis = Summary.millis(nanos);
		return millis >= 1000 ? String.format(Locale.ROOT, "%.2f초", millis / 1000)
				: String.format(Locale.ROOT, "%.0fms", millis);
	}

	private static String ms(long nanos) {
		return f1(Summary.millis(nanos));
	}

	private static double seconds(long nanos) {
		return nanos / 1e9;
	}

	private static String f1(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	private static String csv(Object... values) {
		StringBuilder line = new StringBuilder();
		for (Object value : values) {
			if (!line.isEmpty()) {
				line.append(',');
			}
			line.append(value instanceof Instant instant ? instant.toString() : String.valueOf(value));
		}
		return line.toString();
	}

	private static void append(Path file, String line) {
		try {
			Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
					StandardOpenOption.APPEND);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
