package com.whattoeat.room.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;

import com.whattoeat.common.error.RateLimitExceededException;
import com.whattoeat.common.ratelimit.RateLimitProperties;
import com.whattoeat.common.ratelimit.RateLimitProperties.Bucket;
import com.whattoeat.common.ratelimit.RateLimiter;
import com.whattoeat.room.sse.RoomChannels.RoomChannel;
import com.whattoeat.room.sse.RoomChannels.Subscriber;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class RoomChannelsTest {

	private static final String ROOM = "AbCdE12345";

	private static final String IP = "198.51.100.1";

	/** 한 IP에서 동시에 열 수 있는 방 화면 연결 수. 테스트에서는 작게 둔다 */
	private static final int CONNECTIONS_PER_IP = 3;

	private final RoomChannels channels = new RoomChannels(new RateLimiter(
			new RateLimitProperties(true, new Bucket(100, Duration.ofSeconds(1)), new Bucket(100, Duration.ofSeconds(1)),
					CONNECTIONS_PER_IP),
			Clock.systemUTC()));

	@Test
	@DisplayName("한 사람이 연결(탭)을 여러 개 열어도 한 명으로 세고, 그 사람의 연결이 모두 끊겨야 접속 중에서 빠진다")
	void countsEachParticipantOnce() {
		Subscriber firstTab = subscriber(1);
		Subscriber secondTab = subscriber(1);
		channels.add(ROOM, firstTab);
		channels.add(ROOM, secondTab);
		channels.add(ROOM, subscriber(2));

		assertThat(channels.connectedParticipantIds(ROOM)).containsExactlyInAnyOrder(1L, 2L);

		channels.remove(ROOM, firstTab);
		assertThat(channels.connectedParticipantIds(ROOM)).as("다른 탭이 아직 열려 있다").containsExactlyInAnyOrder(1L, 2L);

		channels.remove(ROOM, secondTab);
		assertThat(channels.connectedParticipantIds(ROOM)).containsExactly(2L);
	}

	@Test
	@DisplayName("접속 중인 사람은 방마다 따로 센다")
	void countsPerRoom() {
		channels.add(ROOM, subscriber(1));
		channels.add("ZzZzZ99999", subscriber(2));

		assertThat(channels.connectedParticipantIds(ROOM)).containsExactly(1L);
		assertThat(channels.connectedParticipantIds("NoOne00000")).isEmpty();
	}

	@Test
	@DisplayName("모두가 마지막으로 받은 접속 중 인원과 지금 인원이 다를 때만 다시 보내야 한다")
	void tellsWhenConnectedCountChanged() {
		RoomChannel channel = channels.add(ROOM, subscriber(1));
		assertThat(channel.connectedCountChanged()).as("아직 아무것도 보내지 않았다").isTrue();

		channel.markSent(1);
		assertThat(channel.connectedCountChanged()).isFalse();

		channels.add(ROOM, subscriber(1));
		assertThat(channel.connectedCountChanged()).as("같은 사람이 탭을 하나 더 열었을 뿐이다").isFalse();

		channels.add(ROOM, subscriber(2));
		assertThat(channel.connectedCountChanged()).as("새 사람이 들어왔다").isTrue();
	}

	@Test
	@DisplayName("서버가 꺼질 때 모든 방의 연결을 한꺼번에 빼서 돌려준다")
	void removesAllConnections() {
		Subscriber first = subscriber(1);
		Subscriber second = subscriber(2);
		Subscriber otherRoom = subscriber(3);
		channels.add(ROOM, first);
		channels.add(ROOM, second);
		channels.add("ZzZzZ99999", otherRoom);

		assertThat(channels.removeAll()).containsExactlyInAnyOrder(first, second, otherRoom);
		assertThat(channels.find(ROOM)).isEmpty();
		assertThat(channels.connectedParticipantIds("ZzZzZ99999")).isEmpty();
		assertThat(channels.removeAll()).as("이미 모두 뺐다").isEmpty();
	}

	@Test
	@DisplayName("한 IP에서 동시에 열 수 있는 연결 수를 넘으면 등록하지 않고, 하나가 끊기면 다시 받는다")
	void limitsConnectionsPerIp() {
		Subscriber first = subscriber(1);
		channels.add(ROOM, first);
		channels.add(ROOM, subscriber(2));
		channels.add("ZzZzZ99999", subscriber(3));

		Subscriber rejected = subscriber(4);
		assertThatThrownBy(() -> channels.add(ROOM, rejected)).as("방이 달라도 같은 IP면 같이 센다")
			.isInstanceOf(RateLimitExceededException.class);
		assertThat(channels.connectedParticipantIds(ROOM)).as("거절한 연결은 목록에 넣지 않는다").containsExactlyInAnyOrder(1L, 2L);
		assertThatCode(() -> channels.add(ROOM, new Subscriber(5, "198.51.100.2", new SseEmitter())))
			.as("다른 IP는 열 수 있다")
			.doesNotThrowAnyException();

		channels.remove(ROOM, first);
		assertThatCode(() -> channels.add(ROOM, subscriber(4))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("같은 연결을 두 번 빼도 IP별 연결 수는 한 번만 줄어서, 한도가 늘어나지 않는다")
	void releasesEachConnectionOnce() {
		Subscriber first = subscriber(1);
		channels.add(ROOM, first);
		channels.add(ROOM, subscriber(2));
		channels.add(ROOM, subscriber(3));

		// 연결이 끝날 때 끝남 알림(onCompletion)과 에러 알림(onError)이 둘 다 와서 두 번 뺄 수 있다.
		channels.remove(ROOM, first);
		channels.remove(ROOM, first);

		channels.add(ROOM, subscriber(4));
		assertThatThrownBy(() -> channels.add(ROOM, subscriber(5))).isInstanceOf(RateLimitExceededException.class);
	}

	@Test
	@DisplayName("서버가 꺼질 때 모두 빼면 IP별 연결 수도 모두 줄어든다")
	void releasesAllConnectionsOnRemoveAll() {
		channels.add(ROOM, subscriber(1));
		channels.add(ROOM, subscriber(2));
		channels.add("ZzZzZ99999", subscriber(3));

		channels.removeAll();

		for (long participantId = 4; participantId < 4 + CONNECTIONS_PER_IP; participantId++) {
			long id = participantId;
			assertThatCode(() -> channels.add(ROOM, subscriber(id))).doesNotThrowAnyException();
		}
	}

	private static Subscriber subscriber(long participantId) {
		return new Subscriber(participantId, IP, new SseEmitter());
	}

}
