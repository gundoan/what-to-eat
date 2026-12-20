import type { ReactNode } from 'react'
import styles from './HostNote.module.css'

type Props = {
  /** 방장만 누르는 버튼("다음 단계로" 등). 주면 안내 아래, 같은 카드 안에 놓는다 */
  children?: ReactNode
}

/**
 * 방장에게만 보이는 카드. 다른 참여자에게는 누가 방장인지 보이지 않는다.
 * 제안, 메뉴 정리, 투표 화면에서는 "다음 단계로"를 이 카드 안에 넣어 화면 아래쪽에 둔다.
 * 참여자의 할 일을 먼저 보여주고, 가끔만 누르는 방장 버튼은 주요 버튼과 떨어뜨리기 위해서다(결정 76번).
 */
export function HostNote({ children }: Props) {
  return (
    <div className={styles.note}>
      <div className={styles.line}>
        <svg className={styles.flag} viewBox="0 0 20 20" width="20" height="20" aria-hidden="true">
          <path className={styles.pole} d="M5 18 V3" />
          <path className={styles.cloth} d="M5 4 C8 2.5 10 5.5 15 4 V11 C10 12.5 8 9.5 5 11 Z" />
        </svg>
        <p className={styles.text}>내가 방장이에요. 다른 사람에게는 보이지 않아요.</p>
      </div>
      {children}
    </div>
  )
}
