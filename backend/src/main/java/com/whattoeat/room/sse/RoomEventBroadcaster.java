package com.whattoeat.room.sse;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.whattoeat.room.application.RoomChangedEvent;
import com.whattoeat.room.application.RoomStateReader;
import com.whattoeat.room.application.RoomView;
import com.whattoeat.room.sse.RoomChannels.RoomChannel;
import com.whattoeat.room.sse.RoomChannels.Subscriber;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 방마다 연결된 SSE 연결(RoomChannels)에, 방 상태가 바뀌면 모두에게 최신 화면 정보를 보낸다.
 *
 * <ul>
 * <li>바뀐 부분이 아니라 화면 정보 전체(방 상태 + 받는 사람 본인의 정보)를 보낸다. 연결이 끊겼다 다시 붙어도 화면이 어긋나지 않는다.</li>
 * <li>방 상태는 모두에게 같고, 본인 정보(me)는 연결마다 그 연결을 연 참여자 것만 붙인다. 다른 사람의 정보는 보내지 않는다.</li>
 * <li>보낼 때마다 DB에서 최신 상태를 다시 읽고, 같은 방에 대한 읽기와 보내기는 한 번에 하나씩 한다.
 * 그래서 늦게 읽은(더 최신인) 상태가 먼저 읽은 상태보다 먼저 도착하는 일이 없다.</li>
 * <li>방 상태를 바꾼 요청은 보내는 일을 맡기기만 하고 바로 끝난다. 읽고 보내는 일은 보내기 전용 스레드가 한다(RoomBroadcastQueue).
 * 그래서 요청이 바꾼 결과(HTTP 응답)가 SSE보다 먼저 도착할 수 있고, 화면은 방 상태의 버전으로 늦게 도착한 옛 상태를 버린다.</li>
 * <li>방 상태에는 "지금 접속 중"인 사람 수도 들어 있다. 새 사람이 방 화면을 열거나, 끊긴 연결을 정리해서 이 숫자가 바뀌면 모두에게 다시 보낸다.</li>
 * </ul>
 */
@Component
public class RoomEventBroadcaster {

	private static final Logger log = LoggerFactory.getLogger(RoomEventBroadcaster.class);

	static final String ROOM_EVENT = "room";

	/**
	 * 하트비트 이벤트 이름. 주석 줄(":")은 브라우저의 자바스크립트가 볼 수 없어서, 이름 있는 이벤트로 보낸다.
	 * 화면은 이 이벤트가 한동안 오지 않으면 연결이 소리 없이 끊긴 것으로 보고 다시 연결한다.
	 */
	static final String HEARTBEAT_EVENT = "ping";

	/** 연결을 이 시간 뒤에 서버가 닫는다. 브라우저(EventSource)는 자동으로 다시 연결한다. */
	private static final long CONNECTION_TIMEOUT_MILLIS = Duration.ofMinutes(30).toMillis();

	/**
	 * 하트비트 간격(초). 서버가 끊긴 연결을 알아채는 시간과, 화면이 소리 없이 끊긴 연결을 알아채는 시간이 모두 이것에 달려 있다.
	 * 화면(frontend/src/api/rooms.ts)은 이 간격의 2.5배 동안 아무것도 받지 못하면 다시 연결한다.
	 */
	private static final long HEARTBEAT_SECONDS = 10;

	private final RoomChannels channels;

	private final RoomStateReader roomStateReader;

	private final RoomBroadcastQueue broadcastQueue;

	RoomEventBroadcaster(RoomChannels channels, RoomStateReader roomStateReader) {
		this.channels = channels;
		this.roomStateReader = roomStateReader;
		this.broadcastQueue = new RoomBroadcastQueue(this::broadcast);
	}

	@PreDestroy
	void stopBroadcasting() {
		broadcastQueue.close();
	}

	/**
	 * 새 연결을 등록하고, 연결되자마자 현재 화면 정보를 한 번 보낸다.
	 *
	 * @param participantId 연결을 연 참여자. 쿠키로 확인한 값이라 다른 사람 행세를 할 수 없다
	 */
	public SseEmitter subscribe(String roomCode, long participantId) {
		Subscriber subscriber = new Subscriber(participantId, new SseEmitter(CONNECTION_TIMEOUT_MILLIS));
		RoomChannel channel = channels.add(roomCode, subscriber);
		SseEmitter emitter = subscriber.emitter();
		emitter.onCompletion(() -> channels.remove(roomCode, subscriber));
		// 시간 초과 때 직접 닫지 않으면 Spring이 이미 응답 중인 연결에 에러 응답을 쓰려다 경고를 남긴다.
		emitter.onTimeout(emitter::complete);
		emitter.onError(error -> channels.remove(roomCode, subscriber));

		synchronized (channel) {
			if (channel.connectedCountChanged()) {
				// 새 사람이 방 화면을 열어서 "지금 접속 중"이 늘었다. 모두에게 보낸다(새 연결도 이걸로 현재 화면을 받는다).
				sendToAll(roomCode, channel);
			}
			else {
				// 이미 접속 중인 사람이 탭을 하나 더 열었거나 다시 연결했다. 인원은 그대로라 새 연결에만 보낸다.
				roomStateReader.read(roomCode)
					.flatMap(views -> views.viewOf(participantId))
					.ifPresent(view -> send(roomCode, subscriber, view));
			}
		}
		return emitter;
	}

	/**
	 * 방 상태를 바꾼 트랜잭션이 커밋된 뒤에만 보낸다. 커밋 전에 보내면 롤백된 상태를 보여줄 수 있다.
	 * <p>
	 * 여기서는 보내는 일을 맡기기만 하고 바로 돌아간다. 이 시점에는 요청이 쓰던 DB 연결이 아직 반납되기 전이라,
	 * 여기서 방 상태를 읽으면 요청 하나가 연결을 둘 쓰게 된다. 그런 요청이 연결 수(10개)만큼 몰리면
	 * 모두 연결을 하나씩 쥔 채 하나씩 더 기다리다 멈춘다(결정 75번).
	 * </p>
	 * 이미 커밋된 요청이 실패한 것처럼 보이지 않도록, 여기서 생기는 예외는 밖으로 던지지 않는다.
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRoomChanged(RoomChangedEvent event) {
		try {
			// 방 화면을 연 사람이 없으면 보낼 곳도 없다.
			if (channels.find(event.roomCode()).isPresent()) {
				broadcastQueue.submit(event.roomCode());
			}
		}
		catch (RuntimeException e) {
			log.warn("방 {} 상태를 보내는 일을 맡기지 못했다", event.roomCode(), e);
		}
	}

	/** 방의 모든 연결에 최신 화면 정보를 보낸다. 보내기 전용 스레드(RoomBroadcastQueue)에서 불린다. */
	private void broadcast(String roomCode) {
		channels.find(roomCode).ifPresent(channel -> {
			synchronized (channel) {
				sendToAll(roomCode, channel);
			}
		});
	}

	/**
	 * 10초마다 하트비트(ping 이벤트)를 보낸다. 하는 일은 세 가지다.
	 * <ul>
	 * <li>오래 조용한 연결은 중간의 프록시가 끊을 수 있어서, 연결이 살아 있게 한다.</li>
	 * <li>서버는 끊긴 연결에 무언가를 보내 봐야 끊긴 것을 알 수 있어서, 끊긴 연결을 이때 정리한다.
	 * 정리해서 "지금 접속 중"이 줄었으면 남은 사람들에게 바뀐 인원을 알린다.</li>
	 * <li>화면은 이 이벤트가 끊기면 연결이 소리 없이 끊긴 것으로 알아챈다(중간의 프록시가 끊김을 전하지 않을 때).</li>
	 * </ul>
	 * 보내는 양은 연결마다 10초에 한 줄이라 아주 적다.
	 */
	@Scheduled(fixedRate = HEARTBEAT_SECONDS, timeUnit = TimeUnit.SECONDS)
	public void sendHeartbeat() {
		channels.forEach((roomCode, channel) -> {
			synchronized (channel) {
				for (Subscriber subscriber : channel.subscribers()) {
					try {
						// 데이터가 빈 이벤트는 브라우저가 무시하므로, 짧은 내용을 넣는다.
						subscriber.emitter().send(SseEmitter.event().name(HEARTBEAT_EVENT).data("ping"));
					}
					catch (IOException | IllegalStateException e) {
						channels.remove(roomCode, subscriber);
					}
				}
				if (channel.connectedCountChanged()) {
					sendToAll(roomCode, channel);
				}
			}
		});
	}

	/**
	 * 방 상태와 모든 사람의 정보를 한 번만 읽고, 연결마다 그 연결 주인의 정보를 붙여 보낸다. 채널로 동기화한 채로 불러야 한다.
	 * 보내다가 끊긴 연결이 나와서 인원이 바뀌면, 다음 하트비트 때 바뀐 인원을 다시 보낸다.
	 */
	private void sendToAll(String roomCode, RoomChannel channel) {
		roomStateReader.read(roomCode).ifPresent(views -> {
			for (Subscriber subscriber : channel.subscribers()) {
				views.viewOf(subscriber.participantId()).ifPresent(view -> send(roomCode, subscriber, view));
			}
			channel.markSent(views.room().connectedCount());
		});
	}

	private void send(String roomCode, Subscriber subscriber, RoomView view) {
		try {
			subscriber.emitter().send(SseEmitter.event().name(ROOM_EVENT).data(view, MediaType.APPLICATION_JSON));
		}
		catch (IOException | IllegalStateException e) {
			// 브라우저가 이미 떠났거나 연결이 닫힌 경우다.
			channels.remove(roomCode, subscriber);
		}
	}

}
