import type { RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { isRevoted } from '../../utils/result'
import { HostNote } from '../layout/HostNote'
import { ParticipantCount } from '../layout/ParticipantCount'
import { MyBallot } from '../MyBallot'
import { ResultSummary } from '../ResultSummary'
import { ShareResultButton } from '../ShareResultButton'
import styles from './FinishedPhase.module.css'
import layout from './PhaseLayout.module.css'

type Props = {
  room: RoomSnapshot
  me: Me
}

/**
 * 메뉴가 결정되어 끝난 화면(참여자용). 결정된 메뉴는 위쪽 풍경의 리본에 있고(RoomPage), 여기에는
 * 어떻게 결정됐는지와 점수표 → 내가 낸 표 → 결과 공유 → 참여 인원 → (방장이면) 방장 카드 순서로 쌓는다.
 * 결과는 참여하지 않은 사람에게 보이는 것과 같고, 내가 낸 표만 더 보인다. 누가 어떻게 찍었는지는 없다.
 */
export function FinishedPhase({ room, me }: Props) {
  const { result } = room
  // 끝난 방에는 항상 결과가 있다.
  if (result === null) return null

  return (
    <section className={layout.phase}>
      <ResultSummary result={result} voteScores={room.voteScores} revoteScores={room.revoteScores} />

      {/* 내 투표지는 마지막 판(재투표를 했으면 재투표)의 것이다. "다 좋음"이었으면 보여줄 표가 없다. */}
      {me.ballot && !me.ballot.allGood && (
        <MyBallot
          ballot={me.ballot}
          menus={room.menus}
          title={isRevoted(result.reason) ? '재투표에서 내가 낸 표' : '내가 낸 표'}
        />
      )}

      {/* 메뉴가 정해지면 새로 참여할 수 없으니, 참여 링크 대신 결과를 보낸다 */}
      <ShareResultButton menuName={result.name} />

      <div className={styles.footer}>
        <ParticipantCount participantCount={room.participantCount} connectedCount={room.connectedCount} />
        {/* 끝난 방에서 방장이 할 일은 없다. 내가 방장이라는 안내만 남긴다 */}
        {me.host && <HostNote />}
      </div>
    </section>
  )
}
