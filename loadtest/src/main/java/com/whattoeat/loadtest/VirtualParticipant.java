package com.whattoeat.loadtest;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import com.whattoeat.loadtest.Metrics.Kind;

/**
 * 가상 참여자 한 명. 실제 사람처럼 방 화면(SSE)을 열어 두고, 단계가 바뀌면 조금 생각한 뒤 버튼을 누른다.
 *
 * <ul>
 * <li>제안: 열에 한 명은 "다 좋음", 나머지는 메뉴 20개 중 하나를 낸다. 겹치는 이름이 생겨서 "이름이 같은 메뉴 정리"도 일어난다.</li>
 * <li>메뉴 정리: 옮길 수 있으면 다섯에 한 명은 "이 메뉴로 하기", 나머지는 "정리 끝냄"을 누른다.</li>
 * <li>투표: 스물에 한 명은 "다 좋음", 나머지는 1~2표를 낸다(+1이 많다). 동점이면 재투표도 같은 방식이다.</li>
 * <li>랜덤 선택: 내가 뽑혔으면 메뉴를 정한다.</li>
 * </ul>
 */
final class VirtualParticipant implements AutoCloseable {

	private static final Set<String> ACTION_PHASES = Set.of("PROPOSING", "MERGING", "VOTING", "REVOTING");

	private final RoomGame game;

	private final Api api;

	private final String cookie;

	final boolean host;

	// 가장 최신 화면 정보. SSE와 버튼 요청의 응답 중 버전이 더 높은 것으로 바꾼다. JSON 전체는 필요할 때만 읽는다.
	private long version = -1;

	private String status;

	private String body;

	private boolean aborted;

	private final CountDownLatch firstEvent = new CountDownLatch(1);

	private volatile SseConnection sse;

	private volatile long lastPing;

	VirtualParticipant(RoomGame game, Api api, String cookie, boolean host, String firstBody) {
		this.game = game;
		this.api = api;
		this.cookie = cookie;
		this.host = host;
		if (firstBody != null) {
			offer(View.versionOf(firstBody), View.statusOf(firstBody), firstBody);
		}
	}

	/** 방 화면을 연다(SSE). 첫 화면 정보가 올 때까지 기다리고, 걸린 시간을 "방 화면 연결"로 남긴다. */
	boolean connect(Duration timeout) throws InterruptedException {
		long start = System.nanoTime();
		try {
			sse = SseConnection.open(api, "/api/rooms/" + game.code() + "/events", cookie, this::onEvent);
		}
		catch (InterruptedException e) {
			throw e;
		}
		catch (Exception e) {
			api.metrics.recordError(Kind.FIRST_EVENT, e.getClass().getSimpleName() + " " + e.getMessage());
			return false;
		}
		if (firstEvent.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
			api.metrics.recordLatency(Kind.FIRST_EVENT, System.nanoTime() - start);
			return true;
		}
		api.metrics.recordError(Kind.FIRST_EVENT, "첫 화면 정보가 오지 않음");
		return false;
	}

	private void onEvent(String name, String data, long receivedAt) {
		if (name.equals("ping")) {
			long previous = lastPing;
			lastPing = receivedAt;
			if (previous != 0) {
				api.metrics.recordHeartbeatGap(receivedAt - previous);
			}
			return;
		}
		if (!name.equals("room")) {
			return;
		}
		api.metrics.recordSseEvent();
		long receivedVersion = View.versionOf(data);
		offer(receivedVersion, View.statusOf(data), data);
		game.tracker().onReceived(this, receivedVersion, receivedAt);
		firstEvent.countDown();
	}

	private synchronized void offer(long newVersion, String newStatus, String newBody) {
		if (newVersion >= version) {
			version = newVersion;
			status = newStatus;
			body = newBody;
			notifyAll();
		}
	}

	private record Latest(long version, String status, String body) {
	}

	private synchronized Latest latest() {
		return new Latest(version, status, body);
	}

	/** 버전이 seen보다 높은 화면 정보가 오거나, 시간이 다 되거나, 판이 중단될 때까지 기다린다. */
	private synchronized void awaitNewer(long seen, long deadline) throws InterruptedException {
		while (version <= seen && !aborted) {
			long left = deadline - System.nanoTime();
			if (left <= 0) {
				return;
			}
			TimeUnit.NANOSECONDS.timedWait(this, left);
		}
	}

	/** 판을 중단한다(다른 참여자가 들어오지 못했을 때 등). 기다리던 참여자가 바로 끝낸다. */
	synchronized void abort() {
		aborted = true;
		notifyAll();
	}

	private synchronized boolean isAborted() {
		return aborted;
	}

	/** 방장의 "시작". */
	void startGame() throws InterruptedException {
		think();
		press(Kind.START, "POST", "/api/rooms/" + game.code() + "/next-phase", Map.of("from", "WAITING"));
	}

	/**
	 * 결과(FINISHED)가 나올 때까지 단계마다 할 일을 한다.
	 *
	 * @return 결과를 받았으면 true
	 */
	boolean play(long deadline) throws InterruptedException {
		Set<String> handled = new HashSet<>();
		Integer pickedTurn = null;
		while (System.nanoTime() < deadline && !isAborted()) {
			Latest now = latest();
			if ("FINISHED".equals(now.status())) {
				return true;
			}
			boolean actionPhase = ACTION_PHASES.contains(now.status()) && !handled.contains(now.status());
			boolean pickPhase = "RANDOM_PICK".equals(now.status());
			if (actionPhase || pickPhase) {
				View view = View.parse(api.json, now.body());
				if (actionPhase) {
					// 메뉴가 없어서 처음부터 끝낸 것으로 보는 사람(메뉴 정리 단계)은 할 일이 없다.
					handled.add(now.status());
					if (!view.me().done()) {
						think();
						act(now.status(), View.parse(api.json, latest().body()));
					}
					continue;
				}
				if (view.me().picking() && !Objects.equals(pickedTurn, view.room().pickTurn())) {
					pickedTurn = view.room().pickTurn();
					think();
					pressMe(Kind.PICK, "POST", "pick", Map.of("menuName", RoomGame.randomMenu()));
					continue;
				}
			}
			awaitNewer(now.version(), deadline);
		}
		return false;
	}

	private void act(String phase, View view) {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		switch (phase) {
			case "PROPOSING" -> {
				if (random.nextInt(10) == 0) {
					pressMe(Kind.ALL_GOOD, "POST", "all-good", null);
				}
				else {
					pressMe(Kind.PROPOSE, "PUT", "proposal", Map.of("menuName", RoomGame.randomMenu()));
				}
			}
			case "MERGING" -> {
				List<String> targets = view.me().mergeTargetIds();
				boolean canMove = view.me().menuId() != null && !view.me().menuJoined() && targets != null
						&& !targets.isEmpty();
				if (canMove && random.nextInt(5) == 0) {
					String target = targets.get(random.nextInt(targets.size()));
					Api.Response moved = pressMe(Kind.MERGE_INTO, "POST", "merge-into", Map.of("targetMenuId", target));
					if (moved.rejected()) {
						// 고르는 사이에 그 메뉴가 다른 메뉴로 옮겨졌거나, 내 메뉴에 다른 메뉴가 들어왔다. 정리 끝냄으로 마친다.
						pressMe(Kind.MERGE_DONE, "POST", "merge-done", null);
					}
				}
				else {
					pressMe(Kind.MERGE_DONE, "POST", "merge-done", null);
				}
			}
			case "VOTING", "REVOTING" -> pressMe(Kind.BALLOT, "PUT", "ballot", ballot(view.room().voteCandidates(), random));
			default -> throw new IllegalStateException("할 일이 없는 단계: " + phase);
		}
	}

	private static Map<String, Object> ballot(List<View.Menu> candidates, ThreadLocalRandom random) {
		if (candidates == null || candidates.isEmpty() || random.nextInt(20) == 0) {
			return Map.of("allGood", true);
		}
		List<View.Menu> shuffled = new ArrayList<>(candidates);
		Collections.shuffle(shuffled, random);
		int count = Math.min(shuffled.size(), 1 + random.nextInt(2));
		List<Map<String, Object>> votes = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			votes.add(Map.of("menuId", shuffled.get(i).id(), "point", random.nextInt(5) == 0 ? -1 : 1));
		}
		return Map.of("votes", votes);
	}

	private Api.Response pressMe(Kind kind, String method, String action, Object body) {
		return press(kind, method, "/api/rooms/" + game.code() + "/me/" + action, body);
	}

	/**
	 * 버튼 하나를 누른다(요청 하나). 성공하면 받은 화면 정보로 바꾸고, 이 행동이 다른 사람 화면에 도착하는지 재기 시작한다.
	 * 에러(5xx, 시간 초과)면 사람처럼 0.5초 뒤 다시 누른다. 두 번까지. 거절(4xx)은 다시 눌러도 같아서 그대로 돌려준다.
	 */
	private Api.Response press(Kind kind, String method, String path, Object body) {
		Api.Response response = null;
		for (int attempt = 0; attempt < 3; attempt++) {
			response = api.send(kind, method, path, cookie, body);
			if (response.ok()) {
				long newVersion = View.versionOf(response.body());
				offer(newVersion, View.statusOf(response.body()), response.body());
				game.tracker().onAction(this, newVersion, response.sentAt());
				return response;
			}
			if (response.rejected() || Thread.currentThread().isInterrupted()) {
				return response;
			}
			sleepQuietly(500);
		}
		return response;
	}

	/** 버튼을 누르기 전에 생각하는 시간. */
	private void think() throws InterruptedException {
		Options options = game.options();
		long min = options.thinkMin().toMillis();
		long max = options.thinkMax().toMillis();
		Thread.sleep(min + ThreadLocalRandom.current().nextLong(Math.max(1, max - min + 1)));
	}

	private static void sleepQuietly(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** 마지막으로 받은 결과(끝나지 않았으면 null). */
	View.Result result() {
		Latest now = latest();
		return now.body() == null ? null : View.parse(api.json, now.body()).room().result();
	}

	@Override
	public void close() {
		SseConnection connection = sse;
		if (connection != null) {
			connection.close();
		}
	}

}
