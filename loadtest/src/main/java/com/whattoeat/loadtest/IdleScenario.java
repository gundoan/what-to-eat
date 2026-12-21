package com.whattoeat.loadtest;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import com.whattoeat.loadtest.Metrics.Snapshot;

/**
 * idle: 방 화면만 열어 둔 연결(SSE)을 단계마다 늘리며(기본 500 → 1,000 → 2,000 → 4,000개), 서버가 연결을 몇 개까지 버티는지 본다.
 *
 * <ul>
 * <li>방을 만들고 모두 들어와 방 화면을 연 뒤, 시작하지 않고 그대로 둔다(대기 중). 실제로 링크를 받고 기다리는 사람들과 같다.</li>
 * <li>연결마다 서버는 10초마다 하트비트를 보낸다. 연결이 많아져서 보내는 일이 밀리면 하트비트 간격이 10초보다 길어진다.</li>
 * <li>방을 열지 못했거나 연결이 끊기면, 운영 서버를 더 괴롭히지 않도록 연결을 더 늘리지 않고 멈춘다.</li>
 * </ul>
 * 서버의 메모리와 CPU는 이 프로그램이 아니라 서버에서 server-stats.sh로 같은 시간에 잰다.
 */
final class IdleScenario {

	/** 방 하나를 열고 모두 들어오기까지 줄 시간. */
	private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(60);

	/** 동시에 여는 방 수. 한꺼번에 수천 명이 들어오는 것은 실제와 다르고, 재려는 것(열어 둔 연결)과도 다르다. */
	private static final int OPEN_PARALLEL = 10;

	private final Api api;

	private final Options options;

	private final Report report;

	/** 열어 둔 방들. 끝날 때 모두 닫는다. */
	private final List<RoomGame> opened = new ArrayList<>();

	IdleScenario(Api api, Options options, Report report) {
		this.api = api;
		this.options = options;
		this.report = report;
	}

	boolean run() throws InterruptedException {
		List<Integer> steps = options.steps();
		boolean allPassed = true;
		try {
			api.metrics.snapshot();
			for (int i = 0; i < steps.size(); i++) {
				int target = steps.get(i);
				Instant started = Instant.now();
				int roomsToOpen = Math.ceilDiv(Math.max(0, target - opened.size() * options.roomSize()),
						options.roomSize());
				System.out.printf("%n방 %d개(%d명씩)를 더 열어 연결 %,d개를 만든다.%n", roomsToOpen, options.roomSize(),
						(opened.size() + roomsToOpen) * options.roomSize());
				int failedRooms = openRooms(roomsToOpen);
				System.out.printf("%d초 동안 지켜본다.%n", options.hold().toSeconds());
				Thread.sleep(options.hold());
				Snapshot snapshot = api.metrics.snapshot();
				Instant ended = Instant.now();
				report.idleStep(i + 1, steps.size(), opened.size(), target, started, ended, snapshot);

				if (failedRooms > 0 || snapshot.streamErrors() > 0) {
					System.out.printf("%n방 %d개를 열지 못했고 연결 %d개가 끊겼다. 연결을 더 늘리지 않고 멈춘다.%n", failedRooms,
							snapshot.streamErrors());
					allPassed = false;
					break;
				}
			}
		}
		finally {
			System.out.println("\n열어 둔 연결을 닫는 중...");
			opened.forEach(RoomGame::close);
		}
		return allPassed;
	}

	/**
	 * 방을 count개 연다. 한 번에 OPEN_PARALLEL개씩 연다.
	 *
	 * @return 열지 못한 방 수. 열지 못한 방은 바로 닫는다
	 */
	private int openRooms(int count) throws InterruptedException {
		Semaphore slots = new Semaphore(OPEN_PARALLEL);
		AtomicInteger failed = new AtomicInteger();
		List<Thread> threads = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			slots.acquire();
			RoomGame room = new RoomGame(api, options, options.roomSize());
			threads.add(Thread.ofVirtual().name("open-room").start(() -> {
				try {
					if (room.openOnly(OPEN_TIMEOUT)) {
						synchronized (opened) {
							opened.add(room);
						}
					}
					else {
						failed.incrementAndGet();
						room.close();
					}
				}
				finally {
					slots.release();
				}
			}));
		}
		for (Thread thread : threads) {
			thread.join();
		}
		return failed.get();
	}

}
