import styles from './Icons.module.css'

/** 투표함과 투표지(결정 이유: 투표, 재투표) */
export function BallotIcon() {
  return (
    <svg className={styles.icon} viewBox="0 0 18 18" width="18" height="18" aria-hidden="true">
      <rect className={styles.box} x="3" y="7" width="12" height="9" rx="1.5" />
      <path className={styles.paper} d="M6.5 7 L7 2.5 L11.5 3 L11 7" />
    </svg>
  )
}

/** 주사위(결정 이유: 무작위, 뽑힌 사람. 랜덤 선택 화면) */
export function DiceIcon() {
  return (
    <svg className={styles.icon} viewBox="0 0 18 18" width="18" height="18" aria-hidden="true">
      <rect className={styles.die} x="2.75" y="2.75" width="12.5" height="12.5" rx="3" />
      <circle className={styles.pip} cx="6.25" cy="6.25" r="1.2" />
      <circle className={styles.pip} cx="9" cy="9" r="1.2" />
      <circle className={styles.pip} cx="11.75" cy="11.75" r="1.2" />
    </svg>
  )
}

/** 김이 나는 그릇(결정 이유: 메뉴가 하나뿐). 머리글의 그릇과 같은 모양이다 */
export function BowlIcon() {
  return (
    <svg className={styles.icon} viewBox="0 0 28 28" width="18" height="18" aria-hidden="true">
      <path className={styles.bowl} d="M4 14 H24 C24 20 19.5 24 14 24 C8.5 24 4 20 4 14 Z" />
      <path className={styles.steam} d="M10 10 C9 8 11 7 10 4.5 M14 10 C13 8 15 7 14 4.5 M18 10 C17 8 19 7 18 4.5" />
    </svg>
  )
}
