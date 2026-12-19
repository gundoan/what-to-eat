import type { RoomStatus } from '../../types/room'
import { trailOf } from '../../utils/phaseTrail'
import styles from './PhaseTrail.module.css'

/**
 * 점과 점을 잇는 물결 길 네 토막. viewBox 350×24 기준이고, 점 가운데는 x=35, 105, 175, 245, 315다
 * (다섯 칸으로 나눈 각 칸의 가운데). 화면 폭에 맞춰 가로로만 늘어난다.
 */
const SEGMENTS = [
  'M35 12 C60 4 80 20 105 12',
  'M105 12 C130 4 150 4 175 12',
  'M175 12 C200 20 220 20 245 12',
  'M245 12 C270 4 290 4 315 12',
]

type Props = {
  status: RoomStatus
}

/** 화면 위쪽 진행 단계: 모이기 → 제안 → 정리 → 투표 → 결정. 지나온 길은 실선, 남은 길은 점선이다. */
export function PhaseTrail({ status }: Props) {
  const steps = trailOf(status)
  const current = steps.findIndex((step) => step.state === 'current')

  return (
    <div className={styles.trail}>
      <svg className={styles.path} viewBox="0 0 350 24" preserveAspectRatio="none" aria-hidden="true">
        {SEGMENTS.map((d, index) => (
          <path key={d} d={d} className={index < current ? styles.walked : styles.ahead} />
        ))}
      </svg>
      <ol className={styles.steps} aria-label="진행 단계">
        {steps.map((step) => (
          <li
            key={step.label}
            className={styles[step.state]}
            aria-current={step.state === 'current' ? 'step' : undefined}
          >
            <span className={styles.dot}>{step.state === 'done' && <CheckIcon />}</span>
            <span className={styles.label}>{step.label}</span>
          </li>
        ))}
      </ol>
    </div>
  )
}

function CheckIcon() {
  return (
    <svg className={styles.check} viewBox="0 0 10 10" width="10" height="10" aria-hidden="true">
      <path d="M2 5.2 L4.2 7.2 L8 3" />
    </svg>
  )
}
