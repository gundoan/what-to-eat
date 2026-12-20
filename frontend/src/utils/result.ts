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
 * 글자 하나가 리본에서 차지하는 폭. 한글 한 글자를 1로 잡았다.
 * 제목 글꼴(동글)을 브라우저에서 재 보니 한글은 글자 크기의 0.57~0.67배, 영어 소문자와 숫자는 0.31~0.34배,
 * 띄어쓰기는 0.2배, 그림 문자(이모지)는 다른 글꼴로 그려져서 1.37배였다.
 */
function charWidth(char: string): number {
  if (char === ' ') return 0.35
  if (/[A-Z]/.test(char)) return 1 // 영어 대문자는 0.53배라 한글과 같이 센다
  if (/[!-~]/.test(char)) return 0.6 // 영어 소문자, 숫자, 문장 부호
  if (/\p{Extended_Pictographic}/u.test(char)) return 2.4
  return 1 // 한글과 그 밖의 글자
}

/**
 * 리본에 쓸 메뉴 이름의 크기. 이름이 길수록 작게 써서, 가장 긴 30자도 리본 안에 들고 아래 그릇과 열린 뚜껑을 가리지 않게 한다.
 * 길이는 글자 수가 아니라 폭(charWidth의 합)으로 잰다. 한글 기준으로
 * 6자까지는 크게, 8자까지는 조금 작게 한 줄로 쓴다. 16자까지는 작게 두 줄까지, 그보다 길면 가장 작게 세 줄까지 쓴다.
 */
export function bannerSize(name: string): BannerSize {
  const width = Array.from(name).reduce((sum, char) => sum + charWidth(char), 0)
  if (width <= 6) return 'large'
  if (width <= 8) return 'medium'
  if (width <= 16) return 'small'
  return 'tiny'
}
