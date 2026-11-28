import type { MergeGroup } from '../types/room'

type Props = {
  groups: MergeGroup[]
}

/** 정리된 메뉴들. 누가 정리했는지는 없다. */
export function MergeGroupList({ groups }: Props) {
  if (groups.length === 0) {
    return <p>아직 합치기가 없어요.</p>
  }
  return (
    <ul className="merge-groups">
      {groups.map((group) => (
        <li key={group.id}>
          {title(group)}
          <span className="hint"> — '{group.representative.name}'(으)로 합쳐졌어요</span>
        </li>
      ))}
    </ul>
  )
}

function title(group: MergeGroup): string {
  if (group.kind === 'DIRECT') {
    return `${movedNames(group)} → ${group.representative.name} (직접 요청)`
  }
  return `${group.menus.map((menu) => menu.name).join(' · ')} (이름이 같음)`
}

/** "이 메뉴로 하기"로 옮긴 메뉴: 남은 메뉴를 뺀 나머지 */
function movedNames(group: MergeGroup): string {
  return group.menus
    .filter((menu) => menu.id !== group.representative.id)
    .map((menu) => menu.name)
    .join(' · ')
}
