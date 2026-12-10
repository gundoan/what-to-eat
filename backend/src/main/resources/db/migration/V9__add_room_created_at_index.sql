-- 오래된 방 정리(기능 8): 매일 "만든 지 7일이 지난 방"을 찾아 지운다.
-- 이 인덱스가 없으면 방이 쌓일수록 그 조회가 방 테이블 전체를 훑는다. 있으면 만든 시각 순서로 오래된 방부터 바로 찾는다.
CREATE INDEX idx_room_created_at ON room (created_at);
