import type { MenuItem } from '../types/room'
import layout from './phases/PhaseLayout.module.css'
import { MenuRow } from './ui/MenuRow'
import styles from './MergeMenuList.module.css'

type Props = {
  menus: MenuItem[]
  myMenuId: string | null
  /** 지금 내 메뉴를 넣을 수 있는 메뉴들(서버가 규칙으로 골라 준다) */
  targetIds: string[]
  onMergeInto: (menuId: string) => void
}

/**
 * 메뉴 정리 단계의 남은 메뉴 목록. 내 메뉴를 넣을 수 있는 메뉴 옆에 "이 메뉴로 하기" 버튼이 있고, 누르면 바로 된다.
 * 내 메뉴를 내려놓는 것이라 상대에게 묻지 않는다. 되돌릴 수 없다는 것은 위 안내에 적어 둔다.
 */
export function MergeMenuList({ menus, myMenuId, targetIds, onMergeInto }: Props) {
  const targets = new Set(targetIds)

  return (
    <ul className={layout.rows}>
      {menus.map((menu) => (
        <MenuRow key={menu.id} name={menu.name} mine={menu.id === myMenuId}>
          {targets.has(menu.id) && (
            <button type="button" className={styles.move} onClick={() => onMergeInto(menu.id)}>
              이 메뉴로 하기
            </button>
          )}
        </MenuRow>
      ))}
    </ul>
  )
}
