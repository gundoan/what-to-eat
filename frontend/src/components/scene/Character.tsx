import type { CharacterColors, CharacterKind } from '../../utils/crowd'
import styles from './Character.module.css'

type Props = {
  kind: CharacterKind
  colors: CharacterColors
  /** 걸어 들어오는 중이면 다리를 흔든다 */
  walking: boolean
}

/**
 * 캐릭터 한 명(만두, 조약돌, 떡). 48×56 칸에 그리고, 칸 크기에 맞춰 늘고 준다.
 * 장식이라 화면 낭독기는 읽지 않는다(풍경 쪽에서 aria-hidden으로 감춘다).
 * 몸 색은 사람마다 달라서 style로 넣는다. 그 색을 모르는 옛 브라우저는 style을 무시하고 CSS의 크림색으로 그린다.
 */
export function Character({ kind, colors, walking }: Props) {
  return (
    <svg viewBox="0 0 48 56" className={styles.character}>
      <ellipse className={styles.shadow} cx="24" cy="52.5" rx="11" ry="2.2" />
      <path className={`${styles.leg} ${walking ? styles.legLeft : ''}`} d="M18.5 40 L18.5 50.5" />
      <path className={`${styles.leg} ${walking ? styles.legRight : ''}`} d="M29.5 40 L29.5 50.5" />
      {kind === 'mandu' && <Mandu colors={colors} />}
      {kind === 'pebble' && <Pebble colors={colors} />}
      {kind === 'tteok' && <Tteok colors={colors} />}
    </svg>
  )
}

/** 만두: 위쪽에 주름이 잡힌 통통한 몸 */
function Mandu({ colors }: { colors: CharacterColors }) {
  return (
    <>
      <path
        className={styles.skin}
        style={{ fill: colors.body }}
        d="M6 42 C5 36 6 32 9 29 A3.4 3.4 0 0 1 11.5 23 A3.4 3.4 0 0 1 16 18.5 A3.4 3.4 0 0 1 21.5 15.5 A3.4 3.4 0 0 1 26.5 15.5 A3.4 3.4 0 0 1 32 18.5 A3.4 3.4 0 0 1 36.5 23 A3.4 3.4 0 0 1 39 29 C42 32 43 36 42 42 Q24 46 6 42 Z"
      />
      <path
        className={styles.crease}
        style={{ stroke: colors.shade }}
        d="M11.5 23 Q13.5 24.5 14 26.5 M16 18.5 Q17.5 20.5 17.8 22.5 M21.5 15.5 Q22.3 17.5 22.3 19.5 M26.5 15.5 Q25.7 17.5 25.7 19.5 M32 18.5 Q30.5 20.5 30.2 22.5 M36.5 23 Q34.5 24.5 34 26.5"
      />
      <ellipse className={styles.shine} cx="14.5" cy="28.5" rx="2.6" ry="1.5" transform="rotate(-35 14.5 28.5)" />
      <circle className={styles.ink} cx="19" cy="33" r="1.8" />
      <circle className={styles.ink} cx="29" cy="33" r="1.8" />
      <path className={styles.line} d="M22.2 36 Q24 37.8 25.8 36" />
      <ellipse className={styles.blush} cx="15.5" cy="36.4" rx="2.4" ry="1.4" />
      <ellipse className={styles.blush} cx="32.5" cy="36.4" rx="2.4" ry="1.4" />
    </>
  )
}

/** 조약돌: 머리에 이끼가 앉은 둥근 돌. 눈을 감고 웃는다 */
function Pebble({ colors }: { colors: CharacterColors }) {
  return (
    <>
      <path
        className={styles.skin}
        style={{ fill: colors.stone }}
        d="M6 38 C5 27 13 17 24 17 C35 17 43 26 42 37 C41.5 43 35 45 24 45 C13 45 6.5 43 6 38 Z"
      />
      <path
        className={styles.moss}
        d="M12 24 C13 19 19 16.5 24 17.5 C29 16 35 18.5 36.5 23 C33 22 31 24 28 23 C25 25 21 23.5 18.5 25 C16 23.5 14 25 12 24 Z"
      />
      <circle className={styles.mossDot} cx="18" cy="21" r=".9" />
      <circle className={styles.mossDot} cx="24" cy="19.6" r=".8" />
      <circle className={styles.mossDot} cx="30.5" cy="20.4" r=".9" />
      <circle className={styles.speckle} style={{ fill: colors.shade }} cx="35" cy="36" r="1" />
      <circle className={styles.speckle} style={{ fill: colors.shade }} cx="37.5" cy="31.5" r=".7" />
      <circle className={styles.speckle} style={{ fill: colors.shade }} cx="11.5" cy="35" r=".8" />
      <path className={styles.eyeArc} d="M17.5 32 Q19.5 30 21.5 32 M26.5 32 Q28.5 30 30.5 32" />
      <path className={styles.line} d="M22.4 35.4 Q24 36.8 25.6 35.4" />
      <ellipse className={styles.blush} cx="15" cy="35.4" rx="2.3" ry="1.3" />
      <ellipse className={styles.blush} cx="33" cy="35.4" rx="2.3" ry="1.3" />
    </>
  )
}

/** 떡: 깨가 붙은 말랑한 네모. 입을 벌리고 웃는다 */
function Tteok({ colors }: { colors: CharacterColors }) {
  return (
    <>
      <path
        className={styles.skin}
        style={{ fill: colors.body }}
        d="M7 24 C7 18.5 10.5 16 24 16 C37.5 16 41 18.5 41 24 L41 37 C41 42.5 37.5 44.5 24 44.5 C10.5 44.5 7 42.5 7 37 Z"
      />
      <path className={styles.crease} style={{ stroke: colors.shade }} d="M8.5 22 C14 24.5 34 24.5 39.5 22" />
      <circle className={styles.sesame} cx="13" cy="19.6" r=".8" />
      <circle className={styles.sesame} cx="18.5" cy="18.6" r=".7" />
      <circle className={styles.sesame} cx="24.5" cy="19.4" r=".8" />
      <circle className={styles.sesame} cx="30" cy="18.7" r=".7" />
      <circle className={styles.sesame} cx="35" cy="19.8" r=".7" />
      <circle className={styles.ink} cx="18.5" cy="31.5" r="1.8" />
      <circle className={styles.ink} cx="29.5" cy="31.5" r="1.8" />
      <path className={styles.mouth} d="M21.8 34.6 Q24 37.8 26.2 34.6 Z" />
      <ellipse className={styles.blush} cx="14.5" cy="34.6" rx="2.4" ry="1.4" />
      <ellipse className={styles.blush} cx="33.5" cy="34.6" rx="2.4" ry="1.4" />
    </>
  )
}
