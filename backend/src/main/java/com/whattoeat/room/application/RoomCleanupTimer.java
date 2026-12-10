package com.whattoeat.room.application;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 매일 새벽 4시(한국 시간)에 만든 지 7일이 지난 방을 지운다. 그래서 방은 만든 뒤 7~8일 동안 남는다.
 * 새벽 4시는 모임에서 메뉴를 고를 일이 가장 적은 시간이라 골랐다.
 * 그 시각에 서버가 꺼져 있어서 못 지운 방은 다음 날 함께 지운다.
 */
@Component
class RoomCleanupTimer {

	private static final Logger log = LoggerFactory.getLogger(RoomCleanupTimer.class);

	private final RoomCleanupService cleanupService;

	private final Clock clock;

	RoomCleanupTimer(RoomCleanupService cleanupService, Clock clock) {
		this.cleanupService = cleanupService;
		this.clock = clock;
	}

	@Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
	void deleteExpiredRooms() {
		int deleted = cleanupService.deleteExpiredRooms(clock.instant());
		// 지운 방이 없어도 남긴다. 이 줄이 매일 보이면 정리가 제대로 돌고 있다는 뜻이다.
		log.info("오래된 방 정리: 만든 지 7일이 지난 방 {}개를 지웠다", deleted);
	}

}
