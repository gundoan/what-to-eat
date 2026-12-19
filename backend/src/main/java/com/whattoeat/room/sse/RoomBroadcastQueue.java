package com.whattoeat.room.sse;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 방 상태를 SSE로 보내는 일을, 요청을 처리하는 스레드가 아니라 보내기 전용 스레드에 맡긴다.
 *
 * <ul>
 * <li>요청은 맡기기만 하고 바로 끝나서, 쓰던 DB 연결을 곧바로 돌려준다. 보내는 스레드는 DB 연결을 한 번에 하나만 쓴다.
 * 그래서 연결을 쥔 채로 연결을 하나 더 기다리는 스레드가 없고, 요청이 몰려도 서로 기다리다 멈추지 않는다(결정 75번).</li>
 * <li>같은 방에 맡긴 일이 아직 시작 전이면 새로 맡기지 않고 하나로 합친다. 보내는 일은 시작한 뒤에 DB에서 최신 상태를 읽으므로,
 * 그 사이에 생긴 변경도 모두 들어간다. 그래서 변경이 몰려도 DB를 변경 수만큼 읽지 않고, 기다리는 일이 방 수보다 많아지지 않는다.</li>
 * </ul>
 */
final class RoomBroadcastQueue implements AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(RoomBroadcastQueue.class);

	/**
	 * 보내는 스레드 수. 스레드마다 DB 연결을 한 번에 하나까지만 쓰므로, 요청이 쓸 연결(모두 10개)을 많이 차지하지 않게 적게 둔다.
	 * 같은 방은 어차피 한 번에 하나씩만 보내므로(RoomChannel로 동기화), 스레드가 둘이면 서로 다른 두 방을 동시에 보낼 수 있다.
	 */
	static final int THREADS = 2;

	private final Executor executor;

	private final Consumer<String> broadcast;

	/** 맡았지만 아직 시작하지 않은 방들. */
	private final Set<String> waiting = ConcurrentHashMap.newKeySet();

	/**
	 * @param broadcast 방 하나에 최신 상태를 보내는 일. 보내기 전용 스레드에서 불린다
	 */
	RoomBroadcastQueue(Consumer<String> broadcast) {
		this(Executors.newFixedThreadPool(THREADS, Thread.ofPlatform().name("room-broadcast-", 1).daemon(true).factory()),
				broadcast);
	}

	/** 테스트가 맡은 일을 원하는 때에 직접 돌릴 수 있게 실행기를 받는다. */
	RoomBroadcastQueue(Executor executor, Consumer<String> broadcast) {
		this.executor = executor;
		this.broadcast = broadcast;
	}

	/**
	 * 이 방에 최신 상태를 보내 달라고 맡긴다. 기다리지 않고 바로 돌아간다.
	 *
	 * @return 새로 맡았으면 true. 같은 방의 일이 아직 시작 전이라 거기에 합쳤으면 false
	 */
	boolean submit(String roomCode) {
		if (!waiting.add(roomCode)) {
			return false;
		}
		try {
			executor.execute(() -> run(roomCode));
		}
		catch (RuntimeException e) {
			// 서버가 꺼지는 중이라 맡을 스레드가 없다. 표시가 남아 다음 변경까지 막지 않게 지운다.
			waiting.remove(roomCode);
			throw e;
		}
		return true;
	}

	private void run(String roomCode) {
		// 시작하자마자 지운다. 이 뒤에 생긴 변경은 새 일로 맡으므로, 놓치는 변경이 없다.
		waiting.remove(roomCode);
		try {
			broadcast.accept(roomCode);
		}
		catch (RuntimeException e) {
			log.warn("방 {} 상태를 SSE로 보내지 못했다", roomCode, e);
		}
	}

	/** 보내기 전용 스레드를 멈춘다. 서버가 꺼질 때 부른다. 아직 보내지 못한 일은 버린다(화면은 다시 연결하며 최신 상태를 받는다). */
	@Override
	public void close() {
		if (executor instanceof ExecutorService service) {
			service.shutdownNow();
		}
	}

}
