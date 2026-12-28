package com.whattoeat.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TokenBucketTest {

	private static final Instant START = Instant.parse("2026-12-28T03:00:00Z");

	/** 한 번에 3개까지, 그 뒤로는 1초에 1개씩 */
	private static final RateLimitProperties.Bucket LIMIT = new RateLimitProperties.Bucket(3, Duration.ofSeconds(1));

	@Test
	@DisplayName("처음에는 통의 크기만큼 한꺼번에 받고, 그다음 요청은 받지 않는다")
	void takesUpToCapacityAtOnce() {
		TokenBucket bucket = new TokenBucket(LIMIT, START);

		assertThat(bucket.tryTake(START)).isTrue();
		assertThat(bucket.tryTake(START)).isTrue();
		assertThat(bucket.tryTake(START)).isTrue();
		assertThat(bucket.tryTake(START)).isFalse();
	}

	@Test
	@DisplayName("쓴 토큰은 정해진 시간마다 하나씩 다시 찬다")
	void refillsOneTokenPerInterval() {
		TokenBucket bucket = emptyBucket();

		assertThat(bucket.tryTake(START.plusMillis(999))).as("아직 하나가 다 차지 않았다").isFalse();
		assertThat(bucket.tryTake(START.plusSeconds(1))).isTrue();
		assertThat(bucket.tryTake(START.plusSeconds(1))).as("1초 동안 하나만 찼다").isFalse();
	}

	@Test
	@DisplayName("오래 쉬어도 통의 크기보다 더 차지 않는다")
	void neverHoldsMoreThanCapacity() {
		TokenBucket bucket = emptyBucket();
		Instant anHourLater = START.plus(Duration.ofHours(1));

		assertThat(bucket.isFull(anHourLater)).isTrue();
		assertThat(bucket.tryTake(anHourLater)).isTrue();
		assertThat(bucket.tryTake(anHourLater)).isTrue();
		assertThat(bucket.tryTake(anHourLater)).isTrue();
		assertThat(bucket.tryTake(anHourLater)).as("한 시간을 쉬었어도 3개까지만 쌓인다").isFalse();
	}

	@Test
	@DisplayName("받지 않을 때는 다음 토큰이 찰 때까지 남은 시간을 알려 준다")
	void tellsTimeUntilNextToken() {
		TokenBucket bucket = emptyBucket();

		assertThat(bucket.timeUntilNextToken(START)).isEqualTo(Duration.ofSeconds(1));
		assertThat(bucket.timeUntilNextToken(START.plusMillis(500))).isEqualTo(Duration.ofMillis(500));
		assertThat(bucket.timeUntilNextToken(START.plusSeconds(1))).as("다 찼다").isZero();
	}

	@Test
	@DisplayName("가득 찼는지는 다시 찬 토큰까지 세어서 판단한다")
	void knowsWhenFull() {
		TokenBucket bucket = new TokenBucket(LIMIT, START);
		assertThat(bucket.isFull(START)).isTrue();

		bucket.tryTake(START);
		assertThat(bucket.isFull(START)).isFalse();
		assertThat(bucket.isFull(START.plusSeconds(1))).isTrue();
	}

	@Test
	@DisplayName("서버 시계가 뒤로 가도 토큰이 잘못 차지 않고, 시계가 다시 앞으로 가면 이어서 찬다")
	void ignoresClockGoingBackwards() {
		TokenBucket bucket = emptyBucket();

		assertThat(bucket.tryTake(START.minusSeconds(10))).isFalse();
		assertThat(bucket.tryTake(START.plusSeconds(1))).as("뒤로 간 시각을 기준으로 다시 세지 않는다").isTrue();
		assertThat(bucket.tryTake(START.plusSeconds(1))).isFalse();
	}

	/** START 시각에 토큰을 다 쓴 통 */
	private static TokenBucket emptyBucket() {
		TokenBucket bucket = new TokenBucket(LIMIT, START);
		while (bucket.tryTake(START)) {
			// 토큰이 없을 때까지 쓴다
		}
		return bucket;
	}

}
