package com.whattoeat.common.ratelimit;

import java.time.Duration;
import java.time.Instant;

/**
 * 토큰 통 하나. 요청 하나가 토큰 하나를 쓰고, 토큰이 없으면 그 요청은 받지 않는다.
 *
 * <ul>
 * <li>처음에는 통이 가득(capacity개) 차 있다. 그래서 잠깐 몰리는 요청(방에 들어오자마자 여는 방 화면, 투표 마감 직전의 제출)은
 * capacity개까지 바로 받는다.</li>
 * <li>쓴 토큰은 refillInterval마다 하나씩 다시 찬다. 그래서 오래 보면 refillInterval에 요청 하나꼴로만 받는다.</li>
 * <li>통은 capacity개보다 더 차지 않는다. 오래 쉬었다고 한꺼번에 더 많이 보낼 수 있게 되지는 않는다.</li>
 * </ul>
 * 스레드 안전하지 않다. {@link RateLimiter}가 잠근 채로만 쓴다.
 */
final class TokenBucket {

	private final int capacity;

	private final long refillNanos;

	/** 남은 토큰. 다시 차는 중인 토큰도 셀 수 있게 소수로 둔다(예: 0.5면 다음 토큰이 반쯤 찼다). */
	private double tokens;

	/** tokens를 마지막으로 계산한 시각 */
	private Instant updatedAt;

	TokenBucket(RateLimitProperties.Bucket limit, Instant now) {
		this.capacity = limit.capacity();
		this.refillNanos = limit.refillInterval().toNanos();
		this.tokens = capacity;
		this.updatedAt = now;
	}

	/** 토큰을 하나 쓴다. 남은 토큰이 없으면 쓰지 않고 false를 돌려준다. */
	boolean tryTake(Instant now) {
		refill(now);
		if (tokens < 1) {
			return false;
		}
		tokens -= 1;
		return true;
	}

	/** 토큰 하나가 다시 찰 때까지 남은 시간. 지금 쓸 수 있는 토큰이 있으면 0이다. */
	Duration timeUntilNextToken(Instant now) {
		refill(now);
		if (tokens >= 1) {
			return Duration.ZERO;
		}
		return Duration.ofNanos((long) Math.ceil((1 - tokens) * refillNanos));
	}

	/** 통이 가득 찼는지. 가득 찬 통은 지워도 다음 요청 때 새로 만드는 통과 같아서, 메모리를 아끼려고 지운다. */
	boolean isFull(Instant now) {
		refill(now);
		return tokens >= capacity;
	}

	private void refill(Instant now) {
		// 서버가 시계를 맞추느라 시각이 뒤로 가면 아무것도 하지 않는다. 시각이 다시 updatedAt을 지나면 그때부터 이어서 찬다.
		if (!now.isAfter(updatedAt)) {
			return;
		}
		long elapsedNanos = Duration.between(updatedAt, now).toNanos();
		tokens = Math.min(capacity, tokens + (double) elapsedNanos / refillNanos);
		updatedAt = now;
	}

}
