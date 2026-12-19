import styles from './HostNote.module.css'

/** 방장에게만 보이는 안내. 다른 참여자에게는 누가 방장인지 보이지 않는다. */
export function HostNote() {
  return (
    <div className={styles.note}>
      <svg className={styles.flag} viewBox="0 0 20 20" width="20" height="20" aria-hidden="true">
        <path className={styles.pole} d="M5 18 V3" />
        <path className={styles.cloth} d="M5 4 C8 2.5 10 5.5 15 4 V11 C10 12.5 8 9.5 5 11 Z" />
      </svg>
      <p className={styles.text}>내가 방장이에요. 다른 사람에게는 보이지 않아요.</p>
    </div>
  )
}
