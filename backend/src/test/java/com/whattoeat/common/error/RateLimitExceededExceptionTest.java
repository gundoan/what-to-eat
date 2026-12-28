package com.whattoeat.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RateLimitExceededExceptionTest {

	@Test
	@DisplayName("다시 시도할 시간은 초 단위로 올려서 알려 준다")
	void roundsUpToWholeSeconds() {
		assertThat(seconds(Duration.ofSeconds(10))).isEqualTo(10);
		assertThat(seconds(Duration.ofMillis(10_001))).isEqualTo(11);
		assertThat(seconds(Duration.ofMillis(100))).isEqualTo(1);
	}

	@Test
	@DisplayName("0초는 '바로 다시'로 읽히므로 적어도 1초를 기다리게 한다")
	void waitsAtLeastOneSecond() {
		assertThat(seconds(Duration.ZERO)).isEqualTo(1);
	}

	private static long seconds(Duration retryAfter) {
		return new RateLimitExceededException(retryAfter).retryAfterSeconds();
	}

}
