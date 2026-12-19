import styles from './MineTag.module.css'

/** "내 메뉴" 꼬리표. 내 화면에만 보인다. 다른 사람에게는 누가 낸 메뉴인지 보이지 않는다. */
export function MineTag() {
  return <span className={styles.tag}>내 메뉴</span>
}
