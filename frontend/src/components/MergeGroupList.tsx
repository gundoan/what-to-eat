import type { MergeGroup } from '../types/room'

type Props = {
  groups: MergeGroup[]
}

/** 정리된 메뉴들: "빠진 메뉴 → 남은 메뉴"와 정리된 까닭. 누가 정리했는지는 없다. */
export function MergeGroupList({ groups }: Props) {
  if (groups.length === 0) {
    return <p>아직 정리된 메뉴가 없어요.</p>
  }
  return (
    <ul className="merge-groups">
      {groups.map((group) => (
        <li key={group.id}>
          {movedNames(group)} → {group.representative.name}
          <span className="hint"> — {reason(group)}</span>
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
