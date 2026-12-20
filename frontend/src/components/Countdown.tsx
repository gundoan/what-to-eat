import { useCountdown } from '../hooks/useCountdown'
import type { RoomSnapshot } from '../hooks/useRoom'
import { formatClock, phaseHasNoLimit } from '../utils/duration'
import styles from './Countdown.module.css'

type Props = {
  room: RoomSnapshot
}

/**
 * 지금 단계의 남은 시간. 방장이 이 단계를 "제한 없음"으로 정했으면 "시간 제한 없음"을 보여준다.
 * 그 밖에 끝나는 시각이 없을 때(랜덤 선택에서 자동 다시 뽑기를 멈췄을 때)는 아무것도 보여주지 않는다.
 */
export function Countdown({ room }: Props) {
  const remaining = useCountdown(room.localDeadline, room.receivedAt)
  if (phaseHasNoLimit(room.status, room.phaseDurations)) {
    return (
      <p className={styles.countdown}>
        <Hourglass />
        시간 제한 없음
      </p>
    )
  }
  if (remaining === null) return null

  return (
    <p className={styles.countdown} aria-live="polite">
      <Hourglass />
      남은 시간 <strong className={styles.clock}>{formatClock(remaining)}</strong>
    </p>
  )
}

/** 모래시계 그림(장식) */
function Hourglass() {
  return (
    <svg className={styles.icon} viewBox="0 0 18 18" width="18" height="18" aria-hidden="true">
      <path d="M4 2 H14 M4 16 H14 M5 2 C5 7 9 7 9 9 C9 11 5 11 5 16 M13 2 C13 7 9 7 9 9 C9 11 13 11 13 16" />
    </svg>
  )
}
