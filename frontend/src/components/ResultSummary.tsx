import type { ComponentType } from 'react'
import type { MenuScore, ResultReason, RoomResult } from '../types/room'
import { decidedRow, isRevoted } from '../utils/result'
import layout from './phases/PhaseLayout.module.css'
import styles from './ResultSummary.module.css'
import { BallotIcon, BowlIcon, DiceIcon } from './ui/Icons'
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

/** 결정 이유 앞의 그림: 투표로 정했으면 투표함, 무작위로 정했거나 뽑힌 사람이 정했으면 주사위, 메뉴가 하나뿐이면 그릇 */
const REASON_ICON: Record<ResultReason, ComponentType> = {
  ONLY_MENU: BowlIcon,
  VOTE: BallotIcon,
  REVOTE: BallotIcon,
  REVOTE_RANDOM: DiceIcon,
  PICKED: DiceIcon,
}

/**
 * 어떻게 결정됐는지와 메뉴별 점수. 참여자와 참여하지 않은 사람에게 똑같이 보인다. 누가 어떻게 찍었는지는 없다.
 * 결정된 메뉴 이름은 이 위, 풍경의 리본(ResultBanner)에 크게 있다.
 * 투표로 정해졌으면 결정을 낸 표의 그 메뉴 줄에 "결정"을 붙인다.
 */
export function ResultSummary({ result, voteScores, revoteScores }: Props) {
  const revoted = isRevoted(result.reason)
  const decided = decidedRow(result, voteScores, revoteScores)
  const Icon = REASON_ICON[result.reason]

  return (
    <>
      <p className={styles.reason}>
        <Icon />
        {REASON_TEXT[result.reason]}
      </p>

      {voteScores.length > 0 && (
        <div className={layout.group}>
          <h3 className={layout.heading}>{revoted ? '첫 투표 결과' : '투표 결과'}</h3>
          <VoteScores scores={voteScores} decidedName={decided?.table === 'vote' ? decided.name : undefined} />
        </div>
      )}
      {revoted && (
        <div className={layout.group}>
          <h3 className={layout.heading}>재투표 결과</h3>
          {revoteScores.length > 0 ? (
            <VoteScores scores={revoteScores} decidedName={decided?.table === 'revote' ? decided.name : undefined} />
          ) : (
            <p className={layout.notice}>재투표에서는 아무도 표를 내지 않았어요.</p>
          )}
        </div>
      )}
    </>
  )
}
