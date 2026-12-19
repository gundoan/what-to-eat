import { useState } from 'react'
import type { VotePoint } from '../types/room'
import { MAX_VOTES, toggleVote, toVotes, type DraftPoints } from '../utils/vote'

/**
 * 제출하기 전에 고르는 표. 메뉴마다 +1이나 -1 중 하나만 고를 수 있고, 모두 합쳐 2표까지다.
 * 규칙 계산은 utils/vote.ts의 toggleVote에 있고, 여기서는 고른 표를 화면 상태로 들고 있기만 한다.
 */
export function useBallotDraft() {
  const [points, setPoints] = useState<DraftPoints>({})

  function toggle(menuId: string, point: VotePoint) {
    setPoints((current) => toggleVote(current, menuId, point))
  }

  const votes = toVotes(points)
  return { points, votes, remaining: MAX_VOTES - votes.length, toggle }
}
