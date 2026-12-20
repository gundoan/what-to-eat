import type { RoomState } from '../types/room'
import { NO_LIMIT } from './duration'

/**
 * 뽑힌 사람에게 걸린 시간 규칙.
 * - limited: 시간 안에 정하지 않으면 다른 사람이 뽑힌다.
 * - stopped: 모두 한 번씩 뽑혀서 자동 다시 뽑기가 멈췄다(시간 제한 없음).
 * - noLimit: 방장이 랜덤 선택을 "제한 없음"으로 정했다.
 */
export type PickTimeRule = 'limited' | 'stopped' | 'noLimit'

/**
 * 지금 랜덤 선택에 걸린 시간 규칙.
 * 끝나는 시각이 없는 경우가 둘이라 단계별 시간으로 구분한다: 방장이 "제한 없음"으로 정한 방(noLimit)과,
 * 시간 제한이 있었지만 모두 한 번씩 뽑혀서 서버가 자동 다시 뽑기를 멈춘 방(stopped).
 */
export function pickTimeRule(room: Pick<RoomState, 'phaseDurations' | 'phaseEndsAt'>): PickTimeRule {
  if (room.phaseDurations.randomPickSeconds === NO_LIMIT) return 'noLimit'
  return room.phaseEndsAt === null ? 'stopped' : 'limited'
}

/**
 * 랜덤 선택으로 넘어온 까닭. 메뉴가 하나도 없으면 제안 단계에서, 있으면 투표 단계에서 넘어온 것이다
 * (투표에서 모두 "다 좋음"을 눌렀거나 아무도 투표하지 않았을 때).
 */
export function randomPickReason(menuCount: number): string {
  return menuCount === 0 ? '아무도 메뉴를 제안하지 않아서' : '아무도 투표하지 않아서'
}

/**
 * 방장에게 "지금 N번째 뽑기예요."를 보여줄지. 두 번째 뽑기부터 보여준다.
 * 누가 뽑혔는지는 비밀이라, 숫자가 없으면 방장은 "다른 사람 뽑기"가 됐는지 알 수 없어 또 누르게 된다.
 */
export function showPickTurn(pickTurn: number | null): pickTurn is number {
  return pickTurn !== null && pickTurn >= 2
}
