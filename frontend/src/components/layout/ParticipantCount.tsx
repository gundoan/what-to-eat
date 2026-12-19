import styles from './ParticipantCount.module.css'

type Props = {
  /** 방에 들어온 적 있는 사람 수. 나가도 줄지 않는다 */
  participantCount: number
  /** 지금 방 화면을 열어 둔 사람 수 */
  connectedCount: number
  /** 풍경 띠 위에 올릴 때 조금 작게 그린다 */
  compact?: boolean
}

/** 참여 인원과 지금 접속 중인 사람 수. 숫자만 보이고, 누가 들어왔는지는 보이지 않는다. */
export function ParticipantCount({ participantCount, connectedCount, compact = false }: Props) {
  return (
    <p className={`${styles.count} ${compact ? styles.compact : ''}`}>
      참여 인원 <strong>{participantCount}명</strong> <span className={styles.online} aria-hidden="true" /> 지금 접속 중{' '}
      <strong>{connectedCount}명</strong>
    </p>
  )
}
