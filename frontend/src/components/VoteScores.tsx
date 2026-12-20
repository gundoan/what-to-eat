import type { MenuScore } from '../types/room'
import styles from './VoteScores.module.css'

type Props = {
  scores: MenuScore[]
  /** 이 표로 결정된 메뉴 이름. 그 줄을 칠하고 "결정"을 붙인다. 이 표가 결정을 내지 않았으면 없다(utils/result.ts의 decidedRow) */
  decidedName?: string
}

/** 메뉴별 점수(총점이 높은 순). 투표가 끝난 뒤에만 보인다. 누가 찍었는지는 없다. */
export function VoteScores({ scores, decidedName }: Props) {
  return (
    <table className={styles.table}>
      <thead>
        <tr>
          <th scope="col">메뉴</th>
          <th scope="col">+1</th>
          <th scope="col">-1</th>
          <th scope="col">총점</th>
        </tr>
      </thead>
      <tbody>
        {scores.map((score) => {
          const decided = score.menu.name === decidedName
          return (
            <tr key={score.menu.id} className={decided ? styles.decided : undefined}>
              <th scope="row">
                <span className={styles.menu}>
                  <span>{score.menu.name}</span>
                  {decided && <span className={styles.pill}>결정</span>}
                </span>
              </th>
              <td>{score.plus}</td>
              <td>{score.minus}</td>
              <td className={styles.total}>{score.total}</td>
            </tr>
          )
        })}
      </tbody>
    </table>
  )
}
