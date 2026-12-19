import type { Me, PhaseDurations } from '../../types/room'
import { formatDuration } from '../../utils/duration'
import { CopyLinkButton } from '../CopyLinkButton'
import { Button } from '../ui/Button'
import styles from './WaitingPhase.module.css'

type Props = {
  me: Me
  phaseDurations: PhaseDurations
  onStart: () => void
}

export function WaitingPhase({ me, phaseDurations, onStart }: Props) {
  const times = [
    { label: '제안', seconds: phaseDurations.proposalSeconds },
    { label: '메뉴 정리', seconds: phaseDurations.mergeSeconds },
    { label: '투표', seconds: phaseDurations.voteSeconds },
    { label: '랜덤 선택', seconds: phaseDurations.randomPickSeconds },
  ]

  return (
    <section className={styles.waiting}>
      {me.host ? (
        <Button variant="primary" onClick={onStart}>
          시작
        </Button>
      ) : (
        <p className={styles.guide}>방장이 시작하면 메뉴 제안이 시작돼요.</p>
      )}
      {/* 대기 중에는 사람을 모으는 것이 할 일이라, 링크 복사를 큰 버튼으로 바로 아래에 둔다 */}
      <CopyLinkButton variant="secondary" />

      <div className={styles.times}>
        <h2 className={styles.heading}>단계별 시간</h2>
        <dl className={styles.grid}>
          {times.map(({ label, seconds }) => (
            <div key={label} className={styles.time}>
              <dt>{label}</dt>
              <dd>{formatDuration(seconds)}</dd>
            </div>
          ))}
        </dl>
      </div>
    </section>
  )
}
