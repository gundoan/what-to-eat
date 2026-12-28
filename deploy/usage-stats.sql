-- 사용 통계 보기(결정 86번). 읽기만 하고 아무것도 바꾸지 않는다.
-- 서버의 what-to-eat 폴더에서 실행한다(docs/deploy.md 9번):
--   docker compose -f compose.prod.yaml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --table "$MYSQL_DATABASE"' < deploy/usage-stats.sql
--
-- 모든 숫자는 all_room_stat 뷰에서 온다. 지운 방(만든 지 7일이 지난 방)의 요약과 아직 있는 방을 합친 것이다.
-- 시각은 DB에 UTC로 저장돼 있어서, 날짜와 시간은 한국 시간(+09:00)으로 바꿔서 나눈다. 한국은 서머타임이 없어서 9시간을 더하면 된다.
-- 결과 칸 이름은 터미널에서 표가 어긋나지 않게 영어로 쓴다. 칸의 뜻은 각 조회 위의 설명에 있다.
-- 시작한 방은 status가 WAITING이 아닌 방이다. started_at은 V11 전에 시작한 방에는 비어 있어서 쓰지 않는다.


-- 1. 전체
-- rooms: 만든 방 / started: 시작한 방 / finished: 메뉴가 결정된 방 / people: 들어온 사람(방마다 센 것을 더함)
-- avg_people_finished: 결정된 방의 평균 참여 인원 / first_room_kst, last_room_kst: 처음과 마지막으로 만든 시각
SELECT COUNT(*)                                                        AS rooms,
       SUM(status <> 'WAITING')                                        AS started,
       SUM(status = 'FINISHED')                                        AS finished,
       SUM(participant_count)                                          AS people,
       ROUND(AVG(CASE WHEN status = 'FINISHED' THEN participant_count END), 1) AS avg_people_finished,
       CONVERT_TZ(MIN(created_at), '+00:00', '+09:00')                 AS first_room_kst,
       CONVERT_TZ(MAX(created_at), '+00:00', '+09:00')                 AS last_room_kst
FROM all_room_stat;


-- 2. 날짜별(한국 시간, 오늘을 포함해 최근 30일). 방이 없는 날은 나오지 않는다.
-- avg_minutes_to_decide: 시작부터 결정까지 걸린 평균 시간(분). 두 시각이 모두 있는 방만 센다.
WITH stat AS (SELECT DATE(CONVERT_TZ(created_at, '+00:00', '+09:00')) AS day_kst, s.*
              FROM all_room_stat s)
SELECT day_kst,
       COUNT(*)                                                                 AS rooms,
       SUM(status <> 'WAITING')                                                 AS started,
       SUM(status = 'FINISHED')                                                 AS finished,
       SUM(participant_count)                                                   AS people,
       ROUND(AVG(CASE WHEN status = 'FINISHED' THEN participant_count END), 1)  AS avg_people_finished,
       ROUND(AVG(TIMESTAMPDIFF(SECOND, started_at, finished_at)) / 60, 1)       AS avg_minutes_to_decide
FROM stat
WHERE day_kst >= DATE(CONVERT_TZ(UTC_TIMESTAMP(), '+00:00', '+09:00')) - INTERVAL 29 DAY
GROUP BY day_kst
ORDER BY day_kst DESC;


-- 3. 어떻게 끝났나(전체 기간)
-- outcome: 결정된 방은 결정 이유, 아니면 "(not finished)"와 멈춘 단계
--   ONLY_MENU 메뉴가 하나뿐 / VOTE 투표 / REVOTE 재투표 / REVOTE_RANDOM 재투표도 동점이라 무작위 / PICKED 뽑힌 사람이 정함
--   (not finished) WAITING은 시작하지 않고 버려진 방이다.
SELECT COALESCE(result_reason, CONCAT('(not finished) ', status)) AS outcome,
       COUNT(*)                                                   AS rooms,
       ROUND(100 * COUNT(*) / SUM(COUNT(*)) OVER (), 1)           AS percent
FROM all_room_stat
GROUP BY outcome
ORDER BY rooms DESC;


-- 4. 참여 인원별(전체 기간). 방장 혼자인 방은 people이 1이다.
SELECT CASE
           WHEN participant_count = 1 THEN '1'
           WHEN participant_count <= 3 THEN '2-3'
           WHEN participant_count <= 6 THEN '4-6'
           WHEN participant_count <= 10 THEN '7-10'
           WHEN participant_count <= 20 THEN '11-20'
           ELSE '21-50'
       END                                                         AS people,
       COUNT(*)                                                    AS rooms,
       SUM(status <> 'WAITING')                                    AS started,
       SUM(status = 'FINISHED')                                    AS finished
FROM all_room_stat
GROUP BY people
ORDER BY MIN(participant_count);


-- 5. 기능을 쓴 방(시작한 방 중에서, 전체 기간)
-- same_name_merge: 이름이 같은 메뉴가 바로 정리된 방 / move_into: "이 메뉴로 하기"를 한 번이라도 한 방
-- revote: 재투표까지 간 방 / random_pick: 랜덤 선택까지 간 방
-- avg_menus: 방마다 제안된 메뉴 수의 평균 / proposal_all_good_pct: 제안 단계에서 "다 좋음"을 누른 사람의 비율
-- vote_all_good_pct: 투표에 참여한 사람 중 "다 좋음"을 누른 사람의 비율
SELECT COUNT(*)                                                                     AS started_rooms,
       SUM(merged_menu_count > direct_merge_count)                                  AS same_name_merge,
       SUM(direct_merge_count > 0)                                                  AS move_into,
       SUM(status = 'REVOTING' OR result_reason IN ('REVOTE', 'REVOTE_RANDOM'))     AS revote,
       SUM(pick_turn_count > 0)                                                     AS random_pick,
       ROUND(AVG(menu_count), 1)                                                    AS avg_menus,
       ROUND(100 * SUM(proposal_all_good_count) / SUM(participant_count), 1)        AS proposal_all_good_pct,
       ROUND(100 * SUM(vote_all_good_count) / NULLIF(SUM(vote_count + vote_all_good_count), 0), 1) AS vote_all_good_pct
FROM all_room_stat
WHERE status <> 'WAITING';


-- 6. 몇 시에 방을 만드나(한국 시간, 전체 기간)
SELECT HOUR(CONVERT_TZ(created_at, '+00:00', '+09:00')) AS hour_kst,
       COUNT(*)                                         AS rooms,
       SUM(status = 'FINISHED')                         AS finished
FROM all_room_stat
GROUP BY hour_kst
ORDER BY hour_kst;


-- 7. 많이 고른 단계 시간(초, 0은 제한 없음). 많이 쓴 조합 5개. 기본값은 300, 300, 300, 60이다.
SELECT proposal_seconds,
       merge_seconds,
       vote_seconds,
       random_pick_seconds,
       COUNT(*) AS rooms
FROM all_room_stat
GROUP BY proposal_seconds, merge_seconds, vote_seconds, random_pick_seconds
ORDER BY rooms DESC
LIMIT 5;
