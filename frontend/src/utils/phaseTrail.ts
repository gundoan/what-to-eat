import type { RoomStatus } from '../types/room'

/** 화면 위쪽 진행 단계의 다섯 칸. 방 상태 7개를 사람이 따라가는 흐름 5개로 묶는다. */
export const TRAIL_LABELS = ['모이기', '제안', '정리', '투표', '결정'] as const

export type TrailLabel = (typeof TRAIL_LABELS)[number]

/** done: 지나온 칸, current: 지금 칸, todo: 아직 안 온 칸 */
export type TrailState = 'done' | 'current' | 'todo'

export type TrailStep = {
  label: TrailLabel
  state: TrailState
}

/**
 * 방 상태가 진행 단계의 몇 번째 칸(0부터)인지.
 * - 재투표는 투표를 한 번 더 하는 것이라 "투표" 칸에 둔다. 재투표라는 것은 머리글의 상태("재투표 중")로 알 수 있다.
 * - 랜덤 선택은 뽑힌 사람이 메뉴를 정하는 단계라 "결정" 칸에 둔다.
 *   아무도 메뉴를 내지 않았으면 제안에서 바로 넘어오기도 해서, "투표" 칸에 두면 하지 않은 투표를 하는 것처럼 보인다.
 * - 끝난 방도 "결정" 칸이다. 메뉴가 정해진 순간을 보여주는 칸이라, 다섯 칸 중 마지막에 머문다.
 */
const STEP_OF: Record<RoomStatus, number> = {
  WAITING: 0,
  PROPOSING: 1,
  MERGING: 2,
  VOTING: 3,
  REVOTING: 3,
  RANDOM_PICK: 4,
  FINISHED: 4,
}

/**
 * 진행 단계 다섯 칸의 상태. 지금 칸보다 앞은 지나온 칸, 뒤는 아직 안 온 칸이다.
 * 건너뛴 단계(예: 메뉴가 하나만 남아 메뉴 정리와 투표 없이 결정)도 지나온 칸으로 보인다.
 */
export function trailOf(status: RoomStatus): TrailStep[] {
  const current = STEP_OF[status]
  return TRAIL_LABELS.map((label, index) => ({
    label,
    state: index < current ? 'done' : index === current ? 'current' : 'todo',
  }))
}
