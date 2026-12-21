package com.whattoeat.loadtest;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * "화면 갱신 시간"을 잰다: 한 사람이 버튼을 누른 순간부터, 방의 다른 사람들 화면(SSE)에 그 결과가 도착하기까지.
 *
 * <p>
 * 서버는 방 상태가 바뀔 때마다 버전을 1씩 올리고, 버튼 요청의 응답에 바뀐 뒤의 버전(V)을 담아 준다.
 * 그래서 다른 사람이 버전 V 이상인 화면 정보를 받은 순간이 "그 행동이 도착한 순간"이다.
 * 가상 참여자가 모두 한 프로그램 안에 있어서, 누른 시각과 받은 시각을 같은 시계(System.nanoTime)로 바로 비교할 수 있다.
 * </p>
 * <ul>
 * <li>서버는 같은 방의 변경이 몰리면 하나로 합쳐 보낸다. 그래도 버전 V 이상이면 V의 변경이 들어 있으므로 도착한 것으로 본다.</li>
 * <li>SSE가 버튼 요청의 응답보다 먼저 도착할 수도 있다. 그래서 받은 기록을 남겨 두었다가, 응답이 오면 이미 받은 사람은 그 시각으로 센다.</li>
 * <li>누른 사람 본인은 응답으로 화면이 바뀌므로 세지 않는다.</li>
 * </ul>
 * 한 방 안의 기록과 계산은 이 객체 하나로 동기화한다.
 */
final class UpdateTracker {

	private final Metrics metrics;

	/** 참여자마다 받은 버전 → 그 버전을 처음 받은 시각. */
	private final Map<VirtualParticipant, TreeMap<Long, Long>> received = new HashMap<>();

	/** 아직 누군가 받지 못한 행동들. */
	private final List<Pending> pending = new ArrayList<>();

	private List<VirtualParticipant> members = List.of();

	private boolean started;

	UpdateTracker(Metrics metrics) {
		this.metrics = metrics;
	}

	/** 모두 방 화면을 연 뒤, 방장이 시작하기 직전에 부른다. 이때부터 잰다. */
	synchronized void start(List<VirtualParticipant> members) {
		this.members = List.copyOf(members);
		members.forEach(member -> received.put(member, new TreeMap<>()));
		started = true;
	}

	/** 참여자가 SSE로 버전 version인 화면 정보를 받았다. */
	synchronized void onReceived(VirtualParticipant receiver, long version, long receivedAt) {
		if (!started) {
			return;
		}
		received.get(receiver).putIfAbsent(version, receivedAt);
		Iterator<Pending> iterator = pending.iterator();
		while (iterator.hasNext()) {
			Pending action = iterator.next();
			if (action.version <= version && action.waiting.remove(receiver)) {
				action.arrived(receivedAt);
				if (action.waiting.isEmpty()) {
					metrics.recordUpdateAll(action.slowest);
					iterator.remove();
				}
			}
		}
		if (pending.isEmpty()) {
			notifyAll();
		}
	}

	/**
	 * 아직 누군가 받지 못한 행동이 모두 도착할 때까지 기다린다. 길어야 timeout까지.
	 * <p>
	 * 판이 끝나면 가상 참여자는 결과를 보는 대로 할 일을 마친다. 그런데 마지막으로 누른 사람은 결과를 SSE보다 응답으로 먼저 안다.
	 * 이때 바로 연결을 닫으면, 그 사람에게 오는 중이던 SSE까지 "못 받은 갱신"으로 잘못 센다.
	 * 실제 브라우저는 결과 화면을 열어 둔 채 마저 받으므로, 닫기 전에 기다린다.
	 * </p>
	 */
	synchronized void awaitDelivered(Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (!pending.isEmpty()) {
			long left = deadline - System.nanoTime();
			if (left <= 0) {
				return;
			}
			TimeUnit.NANOSECONDS.timedWait(this, left);
		}
	}

	/** 참여자가 누른 버튼 요청이 성공했고, 응답의 버전이 version이다. */
	synchronized void onAction(VirtualParticipant actor, long version, long sentAt) {
		if (!started || version < 0) {
			return;
		}
		Pending action = new Pending(version, sentAt);
		for (VirtualParticipant member : members) {
			if (member == actor) {
				continue;
			}
			Map.Entry<Long, Long> already = received.get(member).ceilingEntry(version);
			if (already != null) {
				action.arrived(already.getValue());
			}
			else {
				action.waiting.add(member);
			}
		}
		if (action.waiting.isEmpty()) {
			metrics.recordUpdateAll(action.slowest);
		}
		else {
			pending.add(action);
		}
	}

	/** 판이 끝났다. 끝까지 받지 못한 사람 수를 센다. */
	synchronized void finish() {
		for (Pending action : pending) {
			metrics.recordMissedUpdates(action.waiting.size());
		}
		pending.clear();
	}

	private final class Pending {

		final long version;

		final long sentAt;

		final Set<VirtualParticipant> waiting = new HashSet<>();

		/** 지금까지 받은 사람 중 가장 오래 걸린 시간. 모두 받으면 이것이 "방 전체"의 화면 갱신 시간이다. */
		long slowest;

		Pending(long version, long sentAt) {
			this.version = version;
			this.sentAt = sentAt;
		}

		void arrived(long receivedAt) {
			long took = Math.max(0, receivedAt - sentAt);
			metrics.recordUpdateEach(took);
			slowest = Math.max(slowest, took);
		}

	}

}
