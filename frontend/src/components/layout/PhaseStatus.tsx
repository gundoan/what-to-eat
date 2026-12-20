import type { RoomSnapshot } from '../../hooks/useRoom'
import { Countdown } from '../Countdown'
import styles from './PhaseStatus.module.css'

type Props = {
  room: RoomSnapshot
  /** "N명 중 M명 끝냄"을 보여줄지. 랜덤 선택은 뽑힌 한 사람만 할 일이 있어서 보여주지 않는다 */
  showDone?: boolean
}

/**
 * 단계 화면 맨 위의 상태 줄: 왼쪽에 남은 시간, 오른쪽에 "N명 중 M명 끝냄".
 * 누가 끝냈는지는 보여주지 않고 숫자만 보여준다. N은 들어온 적 있는 참여 인원이라 나간 사람도 들어 있다.
 */
export function PhaseStatus({ room, showDone = true }: Props) {
  return (
    <div className={styles.status}>
      <Countdown room={room} />
      {showDone && (
        <p className={styles.done}>
          {room.participantCount}명 중 <strong>{room.doneCount}명</strong> 끝냄
        </p>
      )}
    </div>
  )
}
