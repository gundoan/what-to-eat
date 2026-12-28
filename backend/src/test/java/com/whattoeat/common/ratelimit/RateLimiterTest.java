package com.whattoeat.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.whattoeat.common.error.RateLimitExceededException;
import com.whattoeat.common.ratelimit.RateLimitProperties.Bucket;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

	private static final String IP = "198.51.100.1";

	private static final String OTHER_IP = "198.51.100.2";

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-28T03:00:00Z"));

	/** 요청은 한 번에 3개, 그 뒤로 1초에 1개. 방 만들기는 한 번에 2개, 그 뒤로 1분에 1개. 방 화면 연결은 동시에 2개 */
	private final RateLimiter limiter = new RateLimiter(properties(true), clock);

	@Test
	@DisplayName("한 IP의 요청이 한도를 넘으면 거절하고, 다음 토큰이 찰 때까지 기다릴 시간을 알려 준다")
	void rejectsRequestsOverLimit() {
		limiter.checkRequest(IP);
		limiter.checkRequest(IP);
		limiter.checkRequest(IP);

		assertThatThrownBy(() -> limiter.checkRequest(IP)).isInstanceOfSatisfying(RateLimitExceededException.class,
				e -> assertThat(e.retryAfterSeconds()).isEqualTo(1));

		clock.advance(Duration.ofSeconds(1));
		assertThatCode(() -> limiter.checkRequest(IP)).as("1초 뒤에는 하나를 받는다").doesNotThrowAnyException();
	}

	@Test
	@DisplayName("요청은 IP마다 따로 센다")
	void countsEachIpSeparately() {
		limiter.checkRequest(IP);
		limiter.checkRequest(IP);
		limiter.checkRequest(IP);
		assertThatThrownBy(() -> limiter.checkRequest(IP)).isInstanceOf(RateLimitExceededException.class);

		assertThatCode(() -> limiter.checkRequest(OTHER_IP)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("방 만들기는 모든 요청의 한도와 따로 센다")
	void limitsRoomCreationSeparately() {
		limiter.checkRoomCreation(IP);
		limiter.checkRoomCreation(IP);

		assertThatThrownBy(() -> limiter.checkRoomCreation(IP)).isInstanceOfSatisfying(
				RateLimitExceededException.class, e -> assertThat(e.retryAfterSeconds()).isEqualTo(60));
		assertThatCode(() -> limiter.checkRequest(IP)).as("다른 요청은 아직 한도가 남았다").doesNotThrowAnyException();
	}

	@Test
	@DisplayName("방 화면 연결은 IP마다 동시에 정해진 수까지만 열고, 하나가 끝나면 다시 열 수 있다")
	void limitsOpenConnections() {
		limiter.openConnection(IP);
		limiter.openConnection(IP);

		assertThatThrownBy(() -> limiter.openConnection(IP)).isInstanceOfSatisfying(RateLimitExceededException.class,
				e -> assertThat(e.retryAfterSeconds()).isEqualTo(5));
		assertThat(limiter.openConnections(IP)).as("거절한 연결은 세지 않는다").isEqualTo(2);
		assertThatCode(() -> limiter.openConnection(OTHER_IP)).as("다른 IP").doesNotThrowAnyException();

		limiter.closeConnection(IP);
		assertThatCode(() -> limiter.openConnection(IP)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("열지 않은 연결이 끝났다고 해도 연결 수가 0 밑으로 내려가 한도가 늘지는 않는다")
	void neverCountsBelowZero() {
		limiter.closeConnection(IP);
		assertThat(limiter.openConnections(IP)).isZero();

		limiter.openConnection(IP);
		limiter.openConnection(IP);
		assertThatThrownBy(() -> limiter.openConnection(IP)).isInstanceOf(RateLimitExceededException.class);
	}

	@Test
	@DisplayName("방 화면 연결이 한꺼번에 몰려도 한도를 넘게 열지 않는다")
	void neverOpensMoreThanLimitConcurrently() throws Exception {
		int attempts = 50;
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> results = new ArrayList<>();
		try (ExecutorService executor = Executors.newFixedThreadPool(attempts)) {
			for (int i = 0; i < attempts; i++) {
				results.add(executor.submit(() -> {
					start.await();
					try {
						limiter.openConnection(IP);
						return true;
					}
					catch (RateLimitExceededException e) {
						return false;
					}
				}));
			}
			start.countDown();
			long opened = 0;
			for (Future<Boolean> result : results) {
				if (result.get()) {
					opened++;
				}
			}
			assertThat(opened).isEqualTo(2);
			assertThat(limiter.openConnections(IP)).isEqualTo(2);
		}
	}

	@Test
	@DisplayName("정리할 때는 가득 찬 통만 지우고, 아직 다시 차는 중인 통은 남긴다")
	void cleansUpOnlyFullBuckets() {
		limiter.checkRequest(IP);
		limiter.checkRoomCreation(OTHER_IP);
		assertThat(limiter.bucketCount()).isEqualTo(2);

		// 1초 뒤: 요청 통(1초에 1개)은 다시 가득 찼고, 방 만들기 통(1분에 1개)은 아직 차는 중이다.
		clock.advance(Duration.ofSeconds(1));
		limiter.cleanUp();

		assertThat(limiter.bucketCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("지운 통은 다음 요청 때 가득 찬 통으로 다시 만든다")
	void startsWithFullBucketAfterCleanUp() {
		limiter.checkRequest(IP);
		clock.advance(Duration.ofSeconds(1));
		limiter.cleanUp();
		assertThat(limiter.bucketCount()).isZero();

		limiter.checkRequest(IP);
		limiter.checkRequest(IP);
		limiter.checkRequest(IP);
		assertThatThrownBy(() -> limiter.checkRequest(IP)).isInstanceOf(RateLimitExceededException.class);
	}

	@Test
	@DisplayName("제한을 끄면 한도를 넘게 보내도 거절하지 않고, 세지도 않는다")
	void allowsEverythingWhenDisabled() {
		RateLimiter disabled = new RateLimiter(properties(false), clock);

		for (int i = 0; i < 100; i++) {
			disabled.checkRequest(IP);
			disabled.checkRoomCreation(IP);
			disabled.openConnection(IP);
		}

		assertThat(disabled.bucketCount()).isZero();
		assertThat(disabled.openConnections(IP)).isZero();
	}

	private static RateLimitProperties properties(boolean enabled) {
		return new RateLimitProperties(enabled, new Bucket(3, Duration.ofSeconds(1)),
				new Bucket(2, Duration.ofMinutes(1)), 2);
	}

	/** 테스트에서 시각을 직접 앞으로 돌리는 시계 */
	private static final class MutableClock extends Clock {

		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException("테스트에서는 쓰지 않는다");
		}

	}

}
