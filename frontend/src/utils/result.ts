import type { MenuScore, ResultReason, RoomResult } from '../types/room'

/** 재투표를 거쳐 정해졌는지. 그러면 첫 투표와 재투표 점수를 나눠 보여준다. */
export function isRevoted(reason: ResultReason): boolean {
  return reason === 'REVOTE' || reason === 'REVOTE_RANDOM'
}

/** 점수표에서 "결정" 꼬리표를 붙일 곳: 어느 표(첫 투표, 재투표)의 어느 메뉴 줄인지 */
export type DecidedRow = { table: 'vote' | 'revote'; name: string }

/**
 * 점수표에서 "결정"을 붙일 표와 메뉴. 투표로 정해졌을 때만, 결정을 낸 표의 그 메뉴 줄에 붙인다.
 * - VOTE: 첫 투표 표.
 * - REVOTE: 재투표 표.
 * - REVOTE_RANDOM: 재투표 표. 재투표에서 아무도 표를 내지 않아 재투표 표가 없으면, 첫 투표에서 동점이었던 메뉴 중에서
 *   고른 것이라 첫 투표 표.
 * - ONLY_MENU, PICKED: 표가 정한 것이 아니라 붙이지 않는다. 뽑힌 사람이 고른 메뉴가 표에 있어도 마찬가지다.
 * 그 표에 결정된 메뉴가 없으면 붙이지 않는다.
 */
export function decidedRow(result: RoomResult, voteScores: MenuScore[], revoteScores: MenuScore[]): DecidedRow | null {
  let table: DecidedRow['table']
  switch (result.reason) {
    case 'VOTE':
      table = 'vote'
      break
    case 'REVOTE':
      table = 'revote'
      break
    case 'REVOTE_RANDOM':
      table = revoteScores.length > 0 ? 'revote' : 'vote'
      break
    default:
      return null
  }
  const scores = table === 'vote' ? voteScores : revoteScores
  return scores.some((score) => score.menu.name === result.name) ? { table, name: result.name } : null
}

/** 결과 화면 리본에 쓰는 메뉴 이름의 크기. 실제 크기는 CSS가 정한다(ResultBanner.module.css) */
export type BannerSize = 'large' | 'medium' | 'small' | 'tiny'

/**
 * 리본에 쓸 메뉴 이름의 크기. 이름이 길수록 작게 써서, 가장 긴 30자도 리본 안에 들어가고 아래 그릇을 가리지 않게 한다.
 * 글자 수는 화면에 보이는 글자 하나를 하나로 센다.
 */
export function bannerSize(name: string): BannerSize {
  const length = Array.from(name).length
  if (length <= 6) return 'large'
  if (length <= 10) return 'medium'
  if (length <= 18) return 'small'
  return 'tiny'
}
