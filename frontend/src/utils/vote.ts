import type { MenuItem, Vote, VotePoint } from '../types/room'

/** 한 사람이 낼 수 있는 표의 수 */
export const MAX_VOTES = 2

/** 제출하기 전에 고른 표. 메뉴 번호마다 +1이나 -1 하나다 */
export type DraftPoints = Record<string, VotePoint>

/**
 * 투표지에서 +1이나 -1 버튼을 눌렀을 때의 다음 투표지. 원래 투표지는 바꾸지 않고 새로 만들어 돌려준다.
 * - 같은 버튼을 다시 누르면 그 표를 취소한다.
 * - 이미 고른 메뉴의 반대 버튼을 누르면 +1과 -1을 바꾼다. 한 메뉴에는 1표만 줄 수 있어서다.
 * - 새 메뉴는 남은 표가 있을 때만 고른다. 2표를 다 썼으면 원래 투표지를 그대로 돌려준다(3표째는 막는다).
 * 서버도 같은 규칙으로 다시 검사한다(화면만 믿지 않는다).
 */
export function toggleVote(points: DraftPoints, menuId: string, point: VotePoint): DraftPoints {
  if (points[menuId] === point) {
    const next = { ...points }
    delete next[menuId]
    return next
  }
  if (menuId in points || Object.keys(points).length < MAX_VOTES) {
    return { ...points, [menuId]: point }
  }
  return points
}

/** 고른 표를 서버에 보낼 모양으로 바꾼다 */
export function toVotes(points: DraftPoints): Vote[] {
  return Object.entries(points).map(([menuId, point]) => ({ menuId, point }))
}

/** 내가 낸 표 하나를 화면에 보여줄 모양 */
export type BallotItem = {
  menuId: string
  name: string
  point: VotePoint
}

/** 내가 낸 표에 메뉴 이름을 붙인다. 메뉴 목록에서 찾지 못하면 "(사라진 메뉴)"로 쓴다. */
export function ballotItems(votes: Vote[], menus: MenuItem[]): BallotItem[] {
  return votes.map((vote) => ({
    menuId: vote.menuId,
    name: menus.find((menu) => menu.id === vote.menuId)?.name ?? '(사라진 메뉴)',
    point: vote.point,
  }))
}
