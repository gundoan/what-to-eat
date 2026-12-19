package com.whattoeat.room.application;

import com.whattoeat.room.domain.Room;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 방이 바뀌었다고 알리는 곳. 방 상태를 바꾼 요청은 모두 이것을 부른다.
 * 커밋된 뒤 SSE로 모두에게 최신 상태를 보내도록 이벤트를 낸다(RoomEventBroadcaster).
 */
@Component
class RoomChanges {

	private final ApplicationEventPublisher events;

	RoomChanges(ApplicationEventPublisher events) {
		this.events = events;
	}

	/** 방을 잠근 트랜잭션 안에서 부른다(RoomAccess.lock). */
	void changed(Room room) {
		events.publishEvent(new RoomChangedEvent(room.getCode()));
	}

}
