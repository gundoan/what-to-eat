-- 방 상태가 바뀔 때마다 1씩 오르는 번호.
-- 화면은 HTTP 응답과 SSE로 방 상태를 받는데 도착 순서가 바뀔 수 있어서, 번호가 낮은 상태를 늦게 도착한 옛 상태로 보고 버린다(결정 75번).
-- 이미 있는 방은 0부터 시작한다.
ALTER TABLE room ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
