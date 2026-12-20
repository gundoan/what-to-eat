import type { ReactNode } from 'react'
import { MineTag } from './MineTag'
import styles from './MenuRow.module.css'

type Props = {
  name: string
  /** 내 메뉴면 꼬리표를 붙인다(내 화면에만 보인다) */
  mine?: boolean
  /** 오른쪽에 놓을 버튼("이 메뉴로 하기", +1과 -1) */
  children?: ReactNode
}

/** 메뉴 한 줄 카드: 왼쪽에 이름과 꼬리표, 오른쪽에 버튼. 메뉴 정리와 투표 화면이 같이 쓴다(투표 시안의 모양). */
export function MenuRow({ name, mine = false, children }: Props) {
  return (
    <li className={styles.row}>
      <span className={styles.label}>
        <span className={styles.name}>{name}</span>
        {mine && <MineTag />}
      </span>
      {children && <span className={styles.actions}>{children}</span>}
    </li>
  )
}
