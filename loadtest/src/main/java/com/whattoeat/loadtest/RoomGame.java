package com.whattoeat.loadtest;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

import com.whattoeat.loadtest.Metrics.Kind;

/**
 * 방 하나에서 한 판을 진행한다. 방장이 방을 만들고, 나머지가 링크로 들어와 방 화면을 열면, 방장이 시작한다.
 * 그다음은 참여자마다 단계마다 버튼을 누르고, 모두 끝내면 서버가 다음 단계로 넘긴다.
 * 참여자 한 명은 가상 스레드 하나가 맡는다.
 */
final class RoomGame {

	private static final String[] MENUS = { "김치찌개", "된장찌개", "부대찌개", "제육볶음", "돈까스", "짜장면", "짬뽕", "탕수육", "피자",
			"치킨", "햄버거", "초밥", "쌀국수", "떡볶이", "칼국수", "냉면", "비빔밥", "순대국", "마라탕", "샐러드" };

	/** 참여자가 링크로 들어오는 시각을 이 범위 안에서 흩는다. 모두 같은 순간에 들어오지는 않으니까. */
	private static final Duration JOIN_SPREAD = Duration.ofSeconds(2);

	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);

	/** 판이 끝난 뒤, 오는 중인 화면 갱신을 받으려고 연결을 닫지 않고 기다리는 시간의 한도. 그래도 오지 않은 것만 "못 받은 갱신"이다. */
	private static final Duration DELIVERY_GRACE = Duration.ofSeconds(10);

	private final Api api;

	private final Options options;

	private final int size;

	private final UpdateTracker tracker;

	private final AtomicReferenceArray<VirtualParticipant> participants;

	private volatile String code;

	RoomGame(Api api, Options options, int size) {
		this.api = api;
		this.options = options;
		this.size = size;
		this.tracker = new UpdateTracker(api.metrics);
		this.participants = new AtomicReferenceArray<>(size);
	}

	String code() {
		return code;
	}

	UpdateTracker tracker() {
		return tracker;
	}

	Options options() {
		return options;
	}

	static String randomMenu() {
		return MENUS[ThreadLocalRandom.current().nextInt(MENUS.length)];
	}

	/**
	 * 한 판을 처음부터 결과까지 한다. 끝나면 모든 SSE 연결을 닫는다.
	 *
	 * @param timeout 한 판에 줄 시간. 넘으면 실패로 센다
	 * @return 모든 참여자가 결과를 받았으면 true
	 */
	boolean play(Duration timeout) {
		try {
			boolean finished = run(timeout, true);
			if (finished) {
				tracker.awaitDelivered(DELIVERY_GRACE);
			}
			return finished;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
		finally {
			close();
		}
	}

	/**
	 * 방을 만들고 모두 들어와 방 화면을 열기까지만 한다. 시작하지 않고 연결을 열어 둔다(idle 시나리오). 닫을 때는 close()를 부른다.
	 *
	 * @return 모두 방 화면을 열었으면 true
	 */
	boolean openOnly(Duration timeout) {
		return run(timeout, false);
	}

	private boolean run(Duration timeout, boolean startGame) {
		long deadline = System.nanoTime() + timeout.toNanos();
		Api.Response created = api.send(Kind.CREATE_ROOM, "POST", "/api/rooms", null, null);
		if (!created.ok()) {
			return false;
		}
		code = api.json.readValue(created.body(), CreatedRoom.class).code();
		participants.set(0, new VirtualParticipant(this, api, created.participantCookie(), true, null));

		CountDownLatch connected = new CountDownLatch(size);
		boolean[] results = new boolean[size];
		List<Thread> threads = new ArrayList<>();
		for (int i = 0; i < size; i++) {
			int index = i;
			threads.add(Thread.ofVirtual()
				.name("participant-" + index)
				.start(() -> results[index] = runParticipant(index, connected, deadline, startGame)));
		}
		try {
			for (Thread thread : threads) {
				long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
				if (!thread.join(Duration.ofMillis(Math.max(1, left) + 5_000))) {
					abort();
					thread.interrupt();
				}
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			abort();
			return false;
		}
		for (boolean result : results) {
			if (!result) {
				return false;
			}
		}
		return true;
	}

	private boolean runParticipant(int index, CountDownLatch connected, long deadline, boolean startGame) {
		boolean counted = false;
		try {
			VirtualParticipant participant = index == 0 ? participants.get(0) : join(index);
			if (participant == null) {
				abort();
				return false;
			}
			boolean ok = participant.connect(CONNECT_TIMEOUT);
			connected.countDown();
			counted = true;
			if (!ok) {
				abort();
				return false;
			}
			if (!startGame) {
				return true;
			}
			if (participant.host) {
				if (!connected.await(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
					abort();
					return false;
				}
				List<VirtualParticipant> members = members();
				if (members.size() != size) {
					abort();
					return false;
				}
				tracker.start(members);
				participant.startGame();
			}
			return participant.play(deadline);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
		catch (RuntimeException e) {
			api.metrics.recordError(Kind.JOIN, "가상 참여자 오류 " + e);
			abort();
			return false;
		}
		finally {
			if (!counted) {
				connected.countDown();
			}
		}
	}

	private VirtualParticipant join(int index) throws InterruptedException {
		Thread.sleep(ThreadLocalRandom.current().nextLong(JOIN_SPREAD.toMillis() + 1));
		Api.Response joined = api.send(Kind.JOIN, "POST", "/api/rooms/" + code + "/participants", null, null);
		if (!joined.ok()) {
			return null;
		}
		VirtualParticipant participant = new VirtualParticipant(this, api, joined.participantCookie(), false,
				joined.body());
		participants.set(index, participant);
		return participant;
	}

	private List<VirtualParticipant> members() {
		List<VirtualParticipant> members = new ArrayList<>();
		for (int i = 0; i < size; i++) {
			VirtualParticipant participant = participants.get(i);
			if (participant != null) {
				members.add(participant);
			}
		}
		return members;
	}

	/** 결과(방장이 마지막으로 받은 화면 기준). */
	View.Result result() {
		VirtualParticipant host = participants.get(0);
		return host == null ? null : host.result();
	}

	private void abort() {
		members().forEach(VirtualParticipant::abort);
	}

	/** 모든 SSE 연결을 닫고, 끝까지 받지 못한 화면 갱신을 센다. */
	void close() {
		members().forEach(VirtualParticipant::close);
		tracker.finish();
	}

	/** 방 만들기 응답. */
	record CreatedRoom(String code) {
	}

}
