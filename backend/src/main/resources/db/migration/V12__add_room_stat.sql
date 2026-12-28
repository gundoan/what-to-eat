-- 사용 통계(결정 86번). 오래된 방 정리가 방을 지우기 전에, 같은 트랜잭션 안에서 방마다 숫자 요약 한 줄을 여기에 남긴다.
-- 메뉴 이름, 방 코드, 참여자 식별값(토큰 해시), IP는 남기지 않는다. 숫자와 시각, 단계 이름만 남긴다.
-- 이 테이블의 행은 지우지 않는다.
--
-- room_id: 지운 방의 번호. 같은 방을 두 번 남기지 못하게 기본 키로 쓴다.
--          MySQL은 AUTO_INCREMENT 번호를 다시 쓰지 않으므로(8.0부터 재시작해도 이어서 센다), 지운 방의 번호가 새 방에 다시 붙지 않는다.
-- status: 지울 때의 방 상태(아래 live_room_stat에서는 지금 상태). 끝난 방은 FINISHED이고, 시작하지 않고 버려진 방은 WAITING이다.
-- result_reason: 어떻게 결정됐는지(room.result_reason과 같다). 끝나지 않은 방은 비어 있다.
-- *_count: 아래 live_room_stat의 설명과 같다.
-- *_seconds: 방장이 정한 단계 시간(room과 같다. 0은 제한 없음).
CREATE TABLE room_stat
(
    room_id                 BIGINT      NOT NULL,
    created_at              DATETIME(6) NOT NULL,
    started_at              DATETIME(6) NULL,
    finished_at             DATETIME(6) NULL,
    status                  VARCHAR(20) NOT NULL,
    result_reason           VARCHAR(20) NULL,
    participant_count       INT         NOT NULL,
    menu_count              INT         NOT NULL,
    proposal_all_good_count INT         NOT NULL,
    merged_menu_count       INT         NOT NULL,
    direct_merge_count      INT         NOT NULL,
    vote_count              INT         NOT NULL,
    vote_all_good_count     INT         NOT NULL,
    revote_count            INT         NOT NULL,
    revote_all_good_count   INT         NOT NULL,
    pick_turn_count         INT         NOT NULL,
    proposal_seconds        INT         NOT NULL,
    merge_seconds           INT         NOT NULL,
    vote_seconds            INT         NOT NULL,
    random_pick_seconds     INT         NOT NULL,
    PRIMARY KEY (room_id),
    -- 통계는 "언제 만든 방인지"로 나눠 보므로, 날짜 범위로 찾는 조회를 빠르게 한다.
    INDEX idx_room_stat_created_at (created_at)
);

-- 아직 지우지 않은 방의 숫자 요약. room_stat과 칸이 같다.
-- 오래된 방 정리는 이 뷰에서 지울 방의 줄을 골라 room_stat에 그대로 넣는다. 그래서 요약하는 방법이 이 한 곳에만 있다.
-- 칸마다 그 방에 딸린 행을 세는 하위 조회다. 행을 세는 테이블은 모두 room_id에 인덱스가 있어서(외래 키), 방마다 인덱스로 바로 찾는다.
CREATE VIEW live_room_stat AS
SELECT r.id                                                                                AS room_id,
       r.created_at,
       r.started_at,
       r.finished_at,
       r.status,
       r.result_reason,
       -- 들어온 적 있는 사람 수(방장 포함). 나가도 줄지 않는다.
       (SELECT COUNT(*) FROM participant p WHERE p.room_id = r.id)                         AS participant_count,
       -- 제안 단계가 끝날 때 남아 있던 메뉴 수. 취소한 메뉴는 지워지고, 정리된 메뉴는 지워지지 않아서 센다.
       (SELECT COUNT(*) FROM menu m WHERE m.room_id = r.id)                                AS menu_count,
       -- 제안 단계에서 "다 좋음"을 누른 사람 수(다시 제안한 사람은 빠진다).
       (SELECT COUNT(*) FROM participant p WHERE p.room_id = r.id AND p.proposal_all_good) AS proposal_all_good_count,
       -- 메뉴 정리로 빠진 메뉴 수(이름이 같아서 정리된 메뉴 + "이 메뉴로 하기"로 옮긴 메뉴).
       -- COUNT(칸)은 비어 있지 않은 값만 센다. 조건을 WHERE에 쓰면 MySQL이 merged_into_id 인덱스로 방 전체의 정리된 메뉴를 훑는 계획을 고를 수 있어서,
       -- 방 번호로만 찾게 한다.
       (SELECT COUNT(m.merged_into_id) FROM menu m WHERE m.room_id = r.id)                 AS merged_menu_count,
       -- "이 메뉴로 하기"를 한 횟수. 한 번에 메뉴 하나가 빠진다.
       (SELECT COUNT(*) FROM merge_group g WHERE g.room_id = r.id AND g.kind = 'DIRECT')   AS direct_merge_count,
       -- 투표(1판)에서 표를 제출한 사람 수와 "다 좋음"을 누른 사람 수.
       (SELECT COUNT(*) FROM ballot b WHERE b.room_id = r.id AND b.vote_round = 1 AND NOT b.all_good) AS vote_count,
       (SELECT COUNT(*) FROM ballot b WHERE b.room_id = r.id AND b.vote_round = 1 AND b.all_good)     AS vote_all_good_count,
       -- 재투표(2판)에서 표를 제출한 사람 수와 "다 좋음"을 누른 사람 수.
       (SELECT COUNT(*) FROM ballot b WHERE b.room_id = r.id AND b.vote_round = 2 AND NOT b.all_good) AS revote_count,
       (SELECT COUNT(*) FROM ballot b WHERE b.room_id = r.id AND b.vote_round = 2 AND b.all_good)     AS revote_all_good_count,
       -- 랜덤 선택에서 사람을 뽑은 횟수(다시 뽑은 것 포함).
       (SELECT COUNT(*) FROM pick_turn t WHERE t.room_id = r.id)                           AS pick_turn_count,
       r.proposal_seconds,
       r.merge_seconds,
       r.vote_seconds,
       r.random_pick_seconds
FROM room r;

-- 통계는 이 뷰로만 본다. 지운 방(room_stat)과 아직 있는 방(live_room_stat)을 합친다.
-- 방을 지우면서 요약을 남기는 일이 한 트랜잭션이라, 한 방이 양쪽에 함께 있거나 양쪽 모두에서 빠지는 순간은 보이지 않는다.
CREATE VIEW all_room_stat AS
SELECT room_id, created_at, started_at, finished_at, status, result_reason,
       participant_count, menu_count, proposal_all_good_count, merged_menu_count, direct_merge_count,
       vote_count, vote_all_good_count, revote_count, revote_all_good_count, pick_turn_count,
       proposal_seconds, merge_seconds, vote_seconds, random_pick_seconds
FROM room_stat
UNION ALL
SELECT room_id, created_at, started_at, finished_at, status, result_reason,
       participant_count, menu_count, proposal_all_good_count, merged_menu_count, direct_merge_count,
       vote_count, vote_all_good_count, revote_count, revote_all_good_count, pick_turn_count,
       proposal_seconds, merge_seconds, vote_seconds, random_pick_seconds
FROM live_room_stat;
