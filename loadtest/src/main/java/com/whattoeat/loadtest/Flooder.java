package com.whattoeat.loadtest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

import com.whattoeat.loadtest.Metrics.Kind;

/**
 * 한 곳(IP 하나)에서 요청을 쉬지 않고 퍼붓는다(--flood-workers). ramp와 같이 돌려서, 요청 수 제한이 다른 방을 지켜 주는지 본다(결정 84번).
 *
 * <ul>
 * <li>방을 하나 만들고 한 명을 더 들여보낸 뒤 시작한다. 들어온 사람은 아무것도 하지 않아서 제안 단계가 끝나지 않는다.
 * 제안 시간은 "제한 없음"으로 만든다.</li>
 * <li>스레드마다 방장의 메뉴를 쉬지 않고 바꿔 낸다(PUT /me/proposal). 낼 때마다 DB에 쓰고 방 상태가 바뀌는, 서버에 무거운 요청이다.</li>
 * <li>거절(429)을 받아도 기다리지 않고 바로 다시 보낸다. 서버를 괴롭히는 프로그램은 Retry-After를 지키지 않는다고 본다.</li>
 * <li>따로 만든 Api(따로 센 값)로 보낸다. 다른 방(정상 사용자)의 결과에 섞이지 않게 하기 위해서다.</li>
 * </ul>
 * --fake-ips와 같이 쓰면 이 방의 요청은 모두 같은 IP(방 코드로 정한 IP)로 나간다.
 */
final class Flooder {

	private static final String[] MENUS = { "김치찌개", "된장찌개" };

	private final Api api;

	private final int workers;

	private final List<Thread> threads = new ArrayList<>();

	private final LongAdder accepted = new LongAdder();

	private final LongAdder limited = new LongAdder();

	private final LongAdder otherRejected = new LongAdder();

	private final LongAdder failed = new LongAdder();

	private volatile boolean stopping;

	private long windowStart = System.nanoTime();

	private Flooder(Api api, int workers) {
		this.api = api;
		this.workers = workers;
	}

	/** 방을 만들고 퍼붓기 시작한다. */
	static Flooder start(Options options) throws Exception {
		Flooder flooder = new Flooder(new Api(options, new Metrics()), options.floodWorkers());
		flooder.begin();
		return flooder;
	}

	private void begin() {
		Api.Response created = api.send(Kind.CREATE_ROOM, "POST", "/api/rooms", null,
				Map.of("proposalSeconds", 0));
		if (!created.ok()) {
			throw new IllegalStateException("퍼붓기에 쓸 방을 만들지 못했다: HTTP " + created.status());
		}
		String code = api.json.readValue(created.body(), RoomGame.CreatedRoom.class).code();
		String host = created.participantCookie();
		String room = "/api/rooms/" + code;
		require(api.send(Kind.JOIN, "POST", room + "/participants", null, null), "한 명 더 들여보내기");
		require(api.send(Kind.START, "POST", room + "/next-phase", host, Map.of("from", "WAITING")), "시작");

		System.out.printf("퍼붓기: 방 하나에서 스레드 %d개가 메뉴를 쉬지 않고 바꿔 낸다.%n", workers);
		for (int i = 0; i < workers; i++) {
			int worker = i;
			threads.add(Thread.ofVirtual().name("flood-" + worker).start(() -> {
				long n = worker;
				while (!stopping) {
					Map<String, String> body = Map.of("menuName", MENUS[(int) (n++ % MENUS.length)]);
					count(api.send(Kind.PROPOSE, "PUT", room + "/me/proposal", host, body));
				}
			}));
		}
	}

	private static void require(Api.Response response, String what) {
		if (!response.ok()) {
			throw new IllegalStateException("퍼붓기 준비(" + what + ")에 실패했다: HTTP " + response.status());
		}
	}

	private void count(Api.Response response) {
		if (response.ok()) {
			accepted.increment();
		}
		else if (response.status() == 429) {
			limited.increment();
		}
		else if (response.rejected()) {
			otherRejected.increment();
		}
		else {
			failed.increment();
		}
	}

	/** 지난번 뒤로 센 값을 비운다. 다른 방을 재기 시작할 때 같이 부른다. */
	synchronized void reset() {
		accepted.reset();
		limited.reset();
		otherRejected.reset();
		failed.reset();
		windowStart = System.nanoTime();
	}

	/** 지난번 reset() 뒤로 센 값을 한 줄로 보여 주고 비운다. */
	synchronized void printStep() {
		double seconds = (System.nanoTime() - windowStart) / 1e9;
		long ok = accepted.sumThenReset();
		long tooMany = limited.sumThenReset();
		long rejected = otherRejected.sumThenReset();
		long errors = failed.sumThenReset();
		long sent = ok + tooMany + rejected + errors;
		System.out.printf(Locale.ROOT,
				"  퍼붓기     %,d건 보냄 (%.0f건/초) · 받아 줌 %,d건 (%.1f건/초) · 429 %,d건 · 그 밖 거절 %,d건 · 에러 %,d건%n", sent,
				sent / seconds, ok, ok / seconds, tooMany, rejected, errors);
		windowStart = System.nanoTime();
	}

	/** 퍼붓기를 멈추고 스레드가 끝나기를 기다린다. */
	void stop() throws InterruptedException {
		stopping = true;
		for (Thread thread : threads) {
			thread.join();
		}
		api.close();
	}

}
