import type { MenuItem } from '../types/room'
import { MineTag } from './ui/MineTag'
import styles from './MenuList.module.css'

type Props = {
  menus: MenuItem[]
  /** 내 메뉴의 번호. 주면 목록에서 내 메뉴에 꼬리표를 붙인다(내 화면에만 보인다) */
  myMenuId?: string | null
}

/**
 * 제안된 메뉴 목록. 서버가 가나다순으로 주고, 누가 냈는지는 없다.
 * 메뉴마다 누를 버튼이 없어서 칩으로 옆으로 이어 붙인다. 메뉴가 30개가 넘어도 한 화면에 들어온다.
 */
export function MenuList({ menus, myMenuId = null }: Props) {
  if (menus.length === 0) {
    return <p className={styles.empty}>아직 제안된 메뉴가 없어요.</p>
  }
  return (
    <ul className={styles.chips}>
      {menus.map((menu) => (
        <li key={menu.id} className={styles.chip}>
          {menu.name}
          {menu.id === myMenuId && <MineTag />}
        </li>
      ))}
    </ul>
  )
}
