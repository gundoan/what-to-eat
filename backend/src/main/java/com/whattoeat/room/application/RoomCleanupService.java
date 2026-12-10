package com.whattoeat.room.application;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.whattoeat.room.domain.RoomRepository;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 오래된 방 정리(기능 8): 만든 지 7일이 지난 방을, 방에 딸린 기록(참여자, 메뉴, 정리 기록, 투표지와 표, 뽑기 차례)과 함께 지운다.
 * 끝났든 아니든 지운다. 지운 방의 링크는 없는 방과 같다(따로 안내하지 않는다).
 *
 * <p>
 * 테이블들은 외래 키로 서로 가리키고 있고, 다른 행이 가리키고 있는 행은 지울 수 없다. 그래서 가리키는 쪽부터 순서대로 지운다.
 * MySQL은 외래 키를 행 하나를 지울 때마다 바로 검사하므로, 서로 가리키는 곳은 지우기 전에 먼저 끊는다.
 * <ul>
 * <li>방 ↔ 메뉴: 메뉴는 방을 가리키고, 끝난 방은 결정된 메뉴를 가리킨다.</li>
 * <li>메뉴 → 메뉴: 다른 메뉴에 들어간 메뉴("이 메뉴로 하기", 이름이 같아서 정리됨)는 남은 메뉴를 가리킨다.</li>
 * </ul>
 * DB에 "가리키는 행도 같이 지우기(ON DELETE CASCADE)"를 걸지 않고 코드에서 지우는 이유는 docs/decisions.md 69번에 있다.
 * 테이블을 새로 만들면 여기서도 지워야 한다. RoomCleanupTest가 테이블 목록이 바뀌면 실패해서 알려준다.
 */
@Service
public class RoomCleanupService {

	/** 방을 남겨 두는 기간. 만든 지 이보다 오래된 방을 지운다. */
	public static final Duration KEEP_FOR = Duration.ofDays(7);

	/**
	 * 한 트랜잭션에서 지우는 방 수. 지우는 동안 그 방들이 잠기므로, 한꺼번에 지우지 않고 나눠서 트랜잭션을 짧게 한다.
	 * 서버가 며칠 꺼져 있다가 켜져서 지울 방이 많이 쌓였을 때를 위한 것이다.
	 */
	public static final int BATCH_SIZE = 100;

	private final RoomRepository roomRepository;

	private final NamedParameterJdbcTemplate jdbc;

	private final TransactionTemplate transactionTemplate;

	RoomCleanupService(RoomRepository roomRepository, NamedParameterJdbcTemplate jdbc,
			TransactionTemplate transactionTemplate) {
		this.roomRepository = roomRepository;
		this.jdbc = jdbc;
		this.transactionTemplate = transactionTemplate;
	}

	/**
	 * 만든 지 7일이 지난 방을 모두 지운다. 정확히 7일 전에 만든 방은 남기고, 그보다 조금이라도 먼저 만든 방을 지운다.
	 *
	 * @param now 지금 시각. 단계 타이머처럼 밖에서 받아서, 테스트가 7일을 기다리지 않고 경계를 확인할 수 있게 한다
	 * @return 지운 방 수
	 */
	public int deleteExpiredRooms(Instant now) {
		Instant cutoff = now.minus(KEEP_FOR);
		int total = 0;
		int deleted;
		do {
			deleted = transactionTemplate.execute(status -> deleteBatch(cutoff));
			total += deleted;
		}
		while (deleted == BATCH_SIZE); // 꽉 채워 지웠으면 더 남아 있을 수 있다
		return total;
	}

	/**
	 * cutoff보다 먼저 만든 방을 오래된 것부터 BATCH_SIZE개까지 지운다. 트랜잭션 안에서 불러야 한다.
	 *
	 * @return 지운 방 수
	 */
	private int deleteBatch(Instant cutoff) {
		List<Long> candidates = roomRepository.findIdsCreatedBefore(cutoff, Limit.of(BATCH_SIZE));
		if (candidates.isEmpty()) {
			return 0;
		}
		// 방부터 잠근다. 방을 바꾸는 다른 요청(참여, 제안, 투표 등)도 모두 방부터 잠그므로, 그 요청과 한 번에 하나씩 일어난다.
		// 그 요청이 먼저면 끝나기를 기다렸다가 그 요청이 만든 행까지 지우고, 지우기가 먼저면 그 요청은 "없는 방"을 만난다.
		List<Long> ids = jdbc.queryForList("SELECT id FROM room WHERE id IN (:ids) FOR UPDATE",
				Map.of("ids", candidates), Long.class);
		if (ids.isEmpty()) {
			return 0;
		}
		Map<String, List<Long>> rooms = Map.of("ids", ids);

		// 1. 서로 가리키는 곳을 끊는다.
		jdbc.update("UPDATE room SET result_menu_id = NULL WHERE id IN (:ids)", rooms);
		jdbc.update("UPDATE menu SET merged_into_id = NULL WHERE room_id IN (:ids)", rooms);

		// 2. 가리키는 쪽부터 지운다(표 → 투표지, 정리 기록의 메뉴 → 정리 기록, ...). 방은 모두가 가리키므로 마지막에 지운다.
		jdbc.update("DELETE FROM vote WHERE ballot_id IN (SELECT id FROM ballot WHERE room_id IN (:ids))", rooms);
		jdbc.update("DELETE FROM ballot WHERE room_id IN (:ids)", rooms);
		jdbc.update("""
				DELETE FROM merge_group_member
				WHERE merge_group_id IN (SELECT id FROM merge_group WHERE room_id IN (:ids))
				""", rooms);
		jdbc.update("DELETE FROM merge_group WHERE room_id IN (:ids)", rooms);
		jdbc.update("DELETE FROM pick_turn WHERE room_id IN (:ids)", rooms);
		jdbc.update("DELETE FROM menu WHERE room_id IN (:ids)", rooms);
		jdbc.update("DELETE FROM participant WHERE room_id IN (:ids)", rooms);
		return jdbc.update("DELETE FROM room WHERE id IN (:ids)", rooms);
	}

}
