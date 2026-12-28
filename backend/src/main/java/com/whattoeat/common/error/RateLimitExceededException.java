package com.whattoeat.common.error;

import java.time.Duration;

/**
 * 한 곳(IP)에서 요청을 너무 많이 보내서 거절할 때 던진다. {@link GlobalExceptionHandler}가 429 응답으로 바꾸고,
 * 몇 초 뒤에 다시 하면 되는지를 Retry-After 헤더로 알려 준다.
 */
public class RateLimitExceededException extends BusinessException {

	private final Duration retryAfter;

	/** @param retryAfter 다시 받아 줄 수 있을 때까지 남은 시간 */
	public RateLimitExceededException(Duration retryAfter) {
		super(ErrorCode.TOO_MANY_REQUESTS);
		this.retryAfter = retryAfter;
	}

	/** 다시 시도할 때까지 기다릴 초. Retry-After 헤더는 초 단위 정수라서 올림하고, 0초는 "바로 다시"로 읽히므로 최소 1초로 둔다. */
	public long retryAfterSeconds() {
		long seconds = retryAfter.toSeconds();
		boolean hasRemainder = retryAfter.toNanosPart() > 0;
		return Math.max(1, hasRemainder ? seconds + 1 : seconds);
	}

}
