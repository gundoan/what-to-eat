package com.whattoeat.room.application;

import com.whattoeat.room.domain.Room;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 방이 바뀌었다고 알리는 곳. 방 상태를 바꾼 요청은 모두 이것을 부른다.
 * <ol>
 * <li>방의 버전을 1 올린다. 화면은 이 번호로 늦게 도착한 옛 상태를 버린다.
 * 서비스는 이것을 부른 뒤에 응답(RoomView)을 만들므로, 응답에도 오른 번호가 들어간다.</li>
 * <li>커밋된 뒤 SSE로 모두에게 최신 상태를 보내도록 이벤트를 낸다(RoomEventBroadcaster).</li>
 * </ol>
 * 둘을 한곳에서 하므로, 바뀌었다고 알렸는데 버전이 그대로인 일이 생기지 않는다.
 */
@Component
class RoomChanges {

	private final ApplicationEventPublisher events;

	RoomChanges(ApplicationEventPublisher events) {
		this.events = events;
	}

	/**
	 * 방을 잠근 트랜잭션 안에서 부른다(RoomAccess.lock). 잠근 채로 올리므로, 버전은 커밋된 순서대로 오른다.
	 * 한 요청에서 두 번 불려도 번호가 2 오를 뿐, 순서는 그대로 지켜진다.
	 */
	void changed(Room room) {
		room.increaseVersion();
		events.publishEvent(new RoomChangedEvent(room.getCode()));
	}

}
