import type { RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { isRevoted } from '../../utils/result'
import { MyBallot } from '../MyBallot'
import { ResultSummary } from '../ResultSummary'
import styles from './FinishedPhase.module.css'

type Props = {
  room: RoomSnapshot
  me: Me
}

/**
 * 메뉴가 결정되어 끝난 화면(참여자용). 결과는 참여하지 않은 사람에게 보이는 것과 같고, 내가 낸 표만 더 보인다.
 * 누가 어떻게 찍었는지는 없다.
 */
export function FinishedPhase({ room, me }: Props) {
  const { result } = room
  // 끝난 방에는 항상 결과가 있다.
  if (result === null) return null

  return (
    <section>
      <ResultSummary result={result} voteScores={room.voteScores} revoteScores={room.revoteScores} />

      {/* 내 투표지는 마지막 판(재투표를 했으면 재투표)의 것이다. "다 좋음"이었으면 보여줄 표가 없다. */}
      {me.ballot && !me.ballot.allGood && (
        <div className={styles.ballot}>
          <MyBallot
            ballot={me.ballot}
            menus={room.menus}
            title={isRevoted(result.reason) ? '재투표에서 내가 낸 표' : '내가 낸 표'}
          />
        </div>
      )}
    </section>
  )
}
