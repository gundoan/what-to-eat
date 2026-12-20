import type { MenuScore, ResultReason, RoomResult } from '../types/room'
import { isRevoted } from '../utils/result'
import { VoteScores } from './VoteScores'

type Props = {
  result: RoomResult
  voteScores: MenuScore[]
  revoteScores: MenuScore[]
}

const REASON_TEXT: Record<ResultReason, string> = {
  ONLY_MENU: '메뉴가 하나라 투표 없이 결정됐어요.',
  VOTE: '투표로 결정됐어요.',
  REVOTE: '첫 투표가 동점이라, 재투표로 결정됐어요.',
  REVOTE_RANDOM: '재투표에서도 정해지지 않아서, 동점이었던 메뉴 중에서 무작위로 정했어요.',
  PICKED: '랜덤으로 뽑힌 사람이 정했어요. 누가 정했는지는 비밀이에요.',
}

/**
 * 어떻게 결정됐는지와 메뉴별 점수. 참여자와 참여하지 않은 사람에게 똑같이 보인다. 누가 어떻게 찍었는지는 없다.
 * 결정된 메뉴 이름은 이 위, 풍경의 리본(ResultBanner)에 크게 있다.
 */
export function ResultSummary({ result, voteScores, revoteScores }: Props) {
  const revoted = isRevoted(result.reason)

  return (
    <>
      <p>{REASON_TEXT[result.reason]}</p>

      {voteScores.length > 0 && (
        <>
          <h3>{revoted ? '첫 투표 결과' : '투표 결과'}</h3>
          <VoteScores scores={voteScores} />
        </>
      )}
      {revoted && (
        <>
          <h3>재투표 결과</h3>
          {revoteScores.length > 0 ? (
            <VoteScores scores={revoteScores} />
          ) : (
            <p>재투표에서는 아무도 표를 내지 않았어요.</p>
          )}
        </>
      )}
    </>
  )
}
