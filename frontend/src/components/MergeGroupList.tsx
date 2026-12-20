import type { MergeGroup } from '../types/room'
import styles from './MergeGroupList.module.css'

type Props = {
  groups: MergeGroup[]
}

/**
 * 정리 현황: "빠진 메뉴 → 남은 메뉴"와 정리된 까닭. 누가 정리했는지는 없다.
 * 빠진 메뉴에는 취소선을 그어서, 어느 메뉴가 빠지고 어느 메뉴가 남았는지 한눈에 보이게 한다.
 */
export function MergeGroupList({ groups }: Props) {
  if (groups.length === 0) {
    return <p className={styles.empty}>아직 정리된 메뉴가 없어요.</p>
  }
  return (
    <ul className={styles.groups}>
      {groups.map((group) => (
        <li key={group.id} className={styles.group}>
          <span className={styles.flow}>
            <span className={styles.moved}>{movedNames(group)}</span> → <strong>{group.representative.name}</strong>
          </span>
          <span className={styles.reason}>{reason(group)}</span>
        </li>
      ))}
    </ul>
  )
}

function reason(group: MergeGroup): string {
  return group.kind === 'AUTO' ? '이름이 같아서 하나로 정리했어요' : '"이 메뉴로 하기"로 옮겼어요'
}

/** 빠진 메뉴: 남은 메뉴를 뺀 나머지 */
function movedNames(group: MergeGroup): string {
  return group.menus
    .filter((menu) => menu.id !== group.representative.id)
    .map((menu) => menu.name)
    .join(' · ')
}
