-- 방장이 "시작"을 누른 시각과 메뉴가 결정된 시각. 사용 통계(결정 86번)에 쓴다.
-- phase_started_at은 단계가 바뀔 때마다 덮어써서, 언제 시작했고 언제 끝났는지가 남지 않는다.
-- started_at: 대기 중인 방(아직 시작하지 않은 방)에서는 비어 있다.
-- finished_at: 메뉴가 결정되기 전에는 비어 있다.
ALTER TABLE room
    ADD COLUMN started_at  DATETIME(6) NULL,
    ADD COLUMN finished_at DATETIME(6) NULL;

-- 이미 있는 방(로컬에서 써 본 데이터)에도 알 수 있는 만큼 채운다.
-- 끝난 방은 결정되는 순간 phase_started_at이 그 시각으로 바뀌었고, 제안 중인 방은 phase_started_at이 시작한 시각이다.
-- 그 사이 단계(메뉴 정리 중, 투표 중 등)에 있는 방과 끝난 방은 시작한 시각을 알 수 없어서 비워 둔다.
UPDATE room SET finished_at = phase_started_at WHERE status = 'FINISHED';
UPDATE room SET started_at = phase_started_at WHERE status = 'PROPOSING';
