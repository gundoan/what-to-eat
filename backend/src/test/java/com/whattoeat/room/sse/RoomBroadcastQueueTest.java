package com.whattoeat.room.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 보내는 일을 맡는 RoomBroadcastQueue. 스레드 대신 맡은 일을 모아 두는 실행기를 넣어서, 테스트가 원하는 때에 일을 하나씩 돌린다.
 */
class RoomBroadcastQueueTest {

	/** 맡은 일. 아직 시작하지 않은 일이 여기에 쌓인다. */
	private final List<Runnable> tasks = new ArrayList<>();

	/** 실제로 보낸 방들(보낸 순서대로). */
	private final List<String> broadcasts = new ArrayList<>();

	@Test
	@DisplayName("같은 방에 맡긴 일이 아직 시작 전이면, 새로 맡기지 않고 하나로 합친다")
	void mergesRequestsForTheSameRoomWhileWaiting() {
		RoomBroadcastQueue queue = new RoomBroadcastQueue(tasks::add, broadcasts::add);

		assertThat(queue.submit("room-a")).isTrue();
		for (int i = 0; i < 9; i++) {
			assertThat(queue.submit("room-a")).isFalse();
		}

		assertThat(tasks).hasSize(1);
		tasks.removeFirst().run();
		assertThat(broadcasts).containsExactly("room-a");
	}

	@Test
	@DisplayName("보내기 시작한 뒤에 방이 또 바뀌면, 새 일로 맡아서 그 변경을 놓치지 않는다")
	void changeDuringBroadcastIsSentAgain() {
		AtomicReference<RoomBroadcastQueue> self = new AtomicReference<>();
		RoomBroadcastQueue queue = new RoomBroadcastQueue(tasks::add, roomCode -> {
			broadcasts.add(roomCode);
			if (broadcasts.size() == 1) {
				self.get().submit(roomCode); // 보내는 동안 방이 또 바뀌었다
			}
		});
		self.set(queue);

		queue.submit("room-a");
		tasks.removeFirst().run();

		assertThat(tasks).as("보내는 동안 바뀐 것은 다음 일로 맡는다").hasSize(1);
		tasks.removeFirst().run();
		assertThat(broadcasts).containsExactly("room-a", "room-a");
	}

	@Test
	@DisplayName("방이 다르면 따로 맡는다")
	void differentRoomsAreSeparate() {
		RoomBroadcastQueue queue = new RoomBroadcastQueue(tasks::add, broadcasts::add);

		queue.submit("room-a");
		queue.submit("room-b");
		queue.submit("room-a");

		assertThat(tasks).hasSize(2);
		tasks.forEach(Runnable::run);
		assertThat(broadcasts).containsExactly("room-a", "room-b");
	}

	@Test
	@DisplayName("보내다가 실패해도 예외를 밖으로 던지지 않고, 그 방의 다음 변경은 다시 맡는다")
	void failureDoesNotBlockTheNextChange() {
		RoomBroadcastQueue queue = new RoomBroadcastQueue(tasks::add, roomCode -> {
			throw new IllegalStateException("DB에서 방 상태를 읽지 못했다");
		});

		queue.submit("room-a");
		tasks.removeFirst().run(); // 실패는 로그로만 남는다

		assertThat(queue.submit("room-a")).isTrue();
		assertThat(tasks).hasSize(1);
	}

	@Test
	@DisplayName("맡을 스레드가 없어서(서버가 꺼지는 중) 맡지 못해도, 그 방을 막지 않고 다음 변경 때 다시 맡는다")
	void rejectedRequestDoesNotBlockTheRoom() {
		AtomicBoolean shuttingDown = new AtomicBoolean(true);
		RoomBroadcastQueue queue = new RoomBroadcastQueue(task -> {
			if (shuttingDown.get()) {
				throw new RejectedExecutionException("꺼지는 중");
			}
			tasks.add(task);
		}, broadcasts::add);

		// 부르는 쪽(RoomEventBroadcaster)이 이 예외를 로그로 남긴다
		assertThatThrownBy(() -> queue.submit("room-a")).isInstanceOf(RejectedExecutionException.class);
		shuttingDown.set(false);

		assertThat(queue.submit("room-a")).isTrue();
		assertThat(tasks).hasSize(1);
	}

}
