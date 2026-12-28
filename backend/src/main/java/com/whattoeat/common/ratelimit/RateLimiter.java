package com.whattoeat.common.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;

import com.whattoeat.common.error.RateLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 한 곳(IP)이 쓰는 양을 센다. 한도를 넘으면 {@link RateLimitExceededException}을 던진다(429 응답).
 *
 * <ul>
 * <li>요청: 모든 API 요청과 방 만들기를 IP마다 토큰 통({@link TokenBucket})으로 센다.</li>
 * <li>방 화면 연결: 시간이 아니라 지금 열려 있는 개수로 센다. 연결은 열려 있는 동안 서버 메모리를 계속 쓰기 때문이다.</li>
 * </ul>
 * 회사나 휴대폰 통신사는 여러 사람이 IP 하나를 같이 쓰므로, 한도는 한 곳에서 50명이 한 방에 들어와도 걸리지 않게 넉넉하게 둔다(결정 84번).
 * <p>
 * 모든 일을 잠금 하나로 차례대로 한다. 잠근 동안 하는 일이 숫자 몇 개 계산뿐이고, 요청이 많아야 초당 수백 개라 서로 기다릴 일이 거의 없다.
 * 서버 한 대의 메모리에만 있어서, 서버를 여러 대로 늘리면 서버마다 따로 센다(docs/scale-out.md 5장).
 * </p>
 */
@Component
public class RateLimiter {

	private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

	/** 방 화면 연결을 거절할 때 알려 주는 다시 시도할 시간. 화면(frontend/src/api/rooms.ts)이 끊긴 연결을 다시 여는 간격과 같다. */
	static final Duration CONNECTION_RETRY_AFTER = Duration.ofSeconds(5);

	private final RateLimitProperties properties;

	private final Clock clock;

	private final Map<String, TokenBucket> requestBuckets = new HashMap<>();

	private final Map<String, TokenBucket> roomCreationBuckets = new HashMap<>();

	/** IP마다 지금 열려 있는 방 화면 연결 수. 0이 되면 지운다. */
	private final Map<String, Integer> openConnections = new HashMap<>();

	/** 마지막으로 로그를 남긴 뒤 거절한 수(한도 종류별). 1분마다 로그로 남기고 비운다. */
	private final Map<Limit, Integer> rejections = new EnumMap<>(Limit.class);

	/** 마지막으로 로그를 남긴 뒤 거절당한 IP. 몇 곳인지만 로그에 남기고, IP 자체는 남기지 않는다. */
	private final Set<String> rejectedIps = new HashSet<>();

	public RateLimiter(RateLimitProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	/** 모든 API 요청마다 부른다. 이 IP의 요청이 한도를 넘었으면 거절한다. */
	public void checkRequest(String ip) {
		take(Limit.REQUEST, requestBuckets, properties.requests(), ip);
	}

	/** 방을 만드는 요청마다 checkRequest와 따로 한 번 더 부른다. 이 IP가 방을 너무 많이 만들었으면 거절한다. */
	public void checkRoomCreation(String ip) {
		take(Limit.ROOM_CREATION, roomCreationBuckets, properties.roomCreation(), ip);
	}

	/**
	 * 방 화면 연결 하나를 연다. 이 IP에서 이미 한도만큼 열려 있으면 거절한다.
	 * 거절하지 않고 돌아왔으면, 그 연결이 끝날 때 {@link #closeConnection}을 꼭 한 번 불러야 한다.
	 */
	public synchronized void openConnection(String ip) {
		if (!properties.enabled()) {
			return;
		}
		int open = openConnections.getOrDefault(ip, 0);
		if (open >= properties.connectionsPerIp()) {
			reject(Limit.CONNECTION, ip);
			throw new RateLimitExceededException(CONNECTION_RETRY_AFTER);
		}
		openConnections.put(ip, open + 1);
	}

	/** 방 화면 연결 하나가 끝났다. openConnection이 받아 준 연결마다 한 번씩만 부른다. */
	public synchronized void closeConnection(String ip) {
		if (!properties.enabled()) {
			return;
		}
		openConnections.computeIfPresent(ip, (key, open) -> open > 1 ? open - 1 : null);
	}

	/**
	 * 1분마다 두 가지를 한다.
	 * <ul>
	 * <li>가득 찬 통을 지운다. 지워도 다음 요청 때 가득 찬 새 통을 만드는 것과 같다. 지우지 않으면 한 번 온 IP마다 통이 계속 쌓인다.</li>
	 * <li>그동안 거절한 요청 수를 한 줄로 남긴다. 거절할 때마다 남기면 누가 요청을 퍼부을 때 로그가 넘친다.</li>
	 * </ul>
	 */
	@Scheduled(fixedRate = 1, timeUnit = TimeUnit.MINUTES)
	public synchronized void cleanUp() {
		Instant now = clock.instant();
		requestBuckets.values().removeIf(bucket -> bucket.isFull(now));
		roomCreationBuckets.values().removeIf(bucket -> bucket.isFull(now));
		if (!rejections.isEmpty()) {
			StringJoiner counts = new StringJoiner(", ");
			rejections.forEach((limit, count) -> counts.add(limit.label + " " + count + "건"));
			log.warn("요청 수 제한: 지난 1분 동안 {}곳에서 온 요청을 거절했다 ({})", rejectedIps.size(), counts);
			rejections.clear();
			rejectedIps.clear();
		}
	}

	/** 지금 남아 있는 토큰 통의 수(요청과 방 만들기를 합쳐서). 테스트에서 정리가 되는지 본다. */
	synchronized int bucketCount() {
		return requestBuckets.size() + roomCreationBuckets.size();
	}

	/** 이 IP에서 지금 열려 있는 방 화면 연결 수 */
	synchronized int openConnections(String ip) {
		return openConnections.getOrDefault(ip, 0);
	}

	private synchronized void take(Limit limit, Map<String, TokenBucket> buckets, RateLimitProperties.Bucket size,
			String ip) {
		if (!properties.enabled()) {
			return;
		}
		Instant now = clock.instant();
		TokenBucket bucket = buckets.computeIfAbsent(ip, key -> new TokenBucket(size, now));
		if (!bucket.tryTake(now)) {
			reject(limit, ip);
			throw new RateLimitExceededException(bucket.timeUntilNextToken(now));
		}
	}

	private void reject(Limit limit, String ip) {
		rejections.merge(limit, 1, Integer::sum);
		rejectedIps.add(ip);
	}

	/** 한도의 종류. 로그에 이름을 남긴다. */
	private enum Limit {

		REQUEST("요청"), ROOM_CREATION("방 만들기"), CONNECTION("방 화면 연결");

		private final String label;

		Limit(String label) {
			this.label = label;
		}

	}

}
