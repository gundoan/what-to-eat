import type { Ballot, MenuItem } from '../types/room'
import { ballotItems } from '../utils/vote'
import layout from './phases/PhaseLayout.module.css'
import styles from './MyBallot.module.css'

type Props = {
  ballot: Ballot
  menus: MenuItem[]
  /** 표 위에 붙일 말. 기본은 "내가 낸 표" */
  title?: string
}

/**
 * 내가 낸 투표지. 내 화면에만 보인다.
 * 표마다 메뉴 이름 옆에 점수를 붙이고, 투표지에서 고를 때와 같은 색(+1 주황, -1 파랑)으로 칠한다.
 */
export function MyBallot({ ballot, menus, title = '내가 낸 표' }: Props) {
  if (ballot.allGood) {
    return <p className={layout.notice}>다 좋음을 눌렀어요. 다른 사람들의 표로 정해져요.</p>
  }
  return (
    <div className={styles.ballot}>
      <p className={styles.title}>{title}</p>
      <ul className={styles.votes}>
        {ballotItems(ballot.votes, menus).map((item) => (
          <li key={item.menuId} className={`${styles.vote} ${item.point > 0 ? styles.plus : styles.minus}`}>
            {item.name} <strong className={styles.point}>{item.point > 0 ? '+1' : '-1'}</strong>
          </li>
        ))}
      </ul>
    </div>
  )
}
