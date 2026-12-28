package com.whattoeat.common.ratelimit;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 요청 수 제한 설정(application.yml의 app.rate-limit). 한도는 모두 IP 하나 기준이다(결정 84번).
 *
 * @param enabled false면 아무것도 막지 않는다. 한 곳에서 많은 사람을 흉내 내는 부하 테스트 때만 끈다.
 * 설정을 빠뜨렸을 때 꺼진 채로 배포되지 않게, 적지 않으면 켜진다
 * @param requests 모든 API 요청(방 만들기 포함)의 한도
 * @param roomCreation 방 만들기의 한도. 방은 DB에 7일 동안 남아서 따로 더 묶는다
 * @param connectionsPerIp 동시에 열어 둘 수 있는 방 화면(SSE) 연결 수
 */
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(@DefaultValue("true") boolean enabled, Bucket requests, Bucket roomCreation,
		int connectionsPerIp) {

	public RateLimitProperties {
		if (requests == null || roomCreation == null || connectionsPerIp < 1) {
			throw new IllegalArgumentException(
					"app.rate-limit의 requests, room-creation, connections-per-ip(1 이상)를 모두 정해야 합니다.");
		}
	}

	/**
	 * 토큰 통 하나의 크기와 다시 차는 속도.
	 *
	 * @param capacity 한 번에 몰려도 받아 주는 요청 수(통의 크기)
	 * @param refillInterval 토큰 하나가 다시 차는 데 걸리는 시간. 오래 보면 이 시간에 요청 하나꼴로 받는다
	 */
	public record Bucket(int capacity, Duration refillInterval) {

		public Bucket {
			if (capacity < 1 || refillInterval == null || refillInterval.isNegative() || refillInterval.isZero()) {
				throw new IllegalArgumentException("통의 크기(capacity)는 1 이상, 다시 차는 시간(refill-interval)은 0보다 길어야 합니다.");
			}
		}

	}

}
