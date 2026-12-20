import { bannerSize } from '../utils/result'
import styles from './ResultBanner.module.css'

type Props = {
  /** 결정된 메뉴 이름(1~30자) */
  name: string
}

/**
 * 결과 화면 풍경 위의 리본: "결정"과 결정된 메뉴 이름. 이 화면의 제목이다.
 * 이름이 길수록 작게 써서, 가장 긴 30자도 리본 안에 들고 아래 그릇을 가리지 않게 한다.
 * 리본 그림은 글자 칸 높이에 맞춰 늘어난다.
 */
export function ResultBanner({ name }: Props) {
  return (
    <div className={styles.banner}>
      <svg className={styles.ribbon} viewBox="0 0 240 70" preserveAspectRatio="none" aria-hidden="true">
        <path className={styles.tails} d="M26 18 H6 L14 35 L6 52 H26 Z M214 18 H234 L226 35 L234 52 H214 Z" />
        <path className={styles.cloth} d="M22 5 C80 1 160 1 218 5 L218 65 C160 61 80 61 22 65 Z" />
      </svg>
      <h2 className={styles.title}>
        <span className={styles.label}>결정</span>
        <span className={`${styles.name} ${styles[bannerSize(name)]}`}>{name}</span>
      </h2>
    </div>
  )
}
