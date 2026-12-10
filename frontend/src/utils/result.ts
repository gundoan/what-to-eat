import type { ResultReason } from '../types/room'

/** 재투표를 거쳐 정해졌는지. 그러면 첫 투표와 재투표 점수를 나눠 보여준다. */
export function isRevoted(reason: ResultReason): boolean {
  return reason === 'REVOTE' || reason === 'REVOTE_RANDOM'
}
