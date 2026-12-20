import styles from './Landscape.module.css'

/** 큰 풍경(대기 화면, 결과 화면)의 뒤 언덕과 앞 풀밭 */
const LARGE_HILL = 'M-4 120 C40 98 82 98 124 112 C164 125 204 94 252 100 C300 106 340 92 394 106 L394 234 L-4 234 Z'
const LARGE_MEADOW = 'M-4 146 C60 134 124 140 192 136 C262 132 330 138 394 131 L394 234 L-4 234 Z'

/** 큰 풍경 가운데의 돗자리: 바탕 → 세로 줄무늬 → 가로 줄무늬 → 테두리 순서로 겹친다 */
function Mat() {
  return (
    <>
      <path className={styles.mat} d="M125 182 L265 182 L283 214 L107 214 Z" />
      <g className={styles.stripes}>
        <path d="M153 182 L167 182 L159.8 214 L142.2 214 Z" />
        <path d="M188 182 L202 182 L203.8 214 L186.2 214 Z" />
        <path d="M223 182 L237 182 L247.8 214 L230.2 214 Z" />
      </g>
      <path className={styles.crossStripe} d="M117.8 194.8 L272.2 194.8 L275.8 201.2 L114.2 201.2 Z" />
      <path className={styles.matEdge} d="M125 182 L265 182 L283 214 L107 214 Z" />
    </>
  )
}

/**
 * 대기 화면의 큰 풍경(390×230): 해와 구름, 나무가 선 언덕, 풀밭, 오른쪽에서 들어오는 오솔길, 가운데 돗자리.
 * 캐릭터는 오솔길 쪽(오른쪽)에서 걸어 들어와 돗자리 둘레에 선다.
 */
export function LargeLandscape() {
  return (
    <svg className={styles.landscape} viewBox="0 0 390 230" aria-hidden="true">
      <circle className={styles.sun} cx="320" cy="44" r="17" />
      <path
        className={styles.cloud}
        d="M36 66 a9 9 0 0 1 15 -9 a12 12 0 0 1 22 2 a8 8 0 0 1 5 15 h-38 a7 7 0 0 1 -4 -8 z"
      />
      <path
        className={`${styles.cloud} ${styles.thin}`}
        d="M214 44 a7 7 0 0 1 12 -6 a9 9 0 0 1 17 2 a6 6 0 0 1 3 11 h-29 a5 5 0 0 1 -3 -7 z"
      />
      <path className={styles.hill} d={LARGE_HILL} />
      <path className={styles.trunk} d="M50 112 L50 96" />
      <circle className={styles.leaves} cx="50" cy="88" r="12" />
      <path className={styles.meadow} d={LARGE_MEADOW} />
      <path
        className={styles.path}
        d="M394 163 C352 162 320 169 286 177 C278 179 272 181 268 183 L270 193 C282 191 302 189 324 187 C352 185 372 184 394 184 Z"
      />
      <Mat />
      <g className={styles.grass}>
        <path d="M22 172 l3 -7 l3 7 l3 -5" />
        <path d="M58 210 l3 -6 l3 6 l3 -4" />
        <path d="M338 212 l3 -7 l3 7 l3 -5" />
        <path d="M300 152 l2.5 -5 l2.5 5" />
        <path d="M96 158 l2.5 -5 l2.5 5" />
      </g>
      <g className={styles.flowers}>
        <circle cx="40" cy="194" r="3" />
        <circle className={styles.yellow} cx="80" cy="222" r="3" />
        <circle cx="356" cy="154" r="2.6" />
        <circle className={styles.yellow} cx="366" cy="224" r="3" />
      </g>
    </svg>
  )
}

type BandProps = {
  /** 오른쪽에 투표함을 그린다(투표, 재투표) */
  ballotBox: boolean
}

/** 제안부터 랜덤 선택까지 쓰는 낮은 풍경 띠(390×110). 화면을 덜 차지하게 하늘과 언덕만 남겼다 */
export function BandLandscape({ ballotBox }: BandProps) {
  return (
    <svg className={styles.landscape} viewBox="0 0 390 110" aria-hidden="true">
      <path
        className={`${styles.cloud} ${styles.thin}`}
        d="M292 26 a7 7 0 0 1 12 -6 a9 9 0 0 1 17 2 a6 6 0 0 1 3 11 h-29 a5 5 0 0 1 -3 -7 z"
      />
      <path
        className={styles.hill}
        d="M-4 58 C50 44 100 46 150 54 C200 62 250 42 300 46 C340 49 370 42 394 46 L394 114 L-4 114 Z"
      />
      <path className={styles.meadow} d="M-4 72 C70 64 140 68 200 66 C270 63 330 68 394 62 L394 114 L-4 114 Z" />
      {ballotBox && (
        <g>
          <path className={styles.ballot} d="M343 73 L345 61 L354 62.5 L351 73" />
          <path className={styles.boxLid} d="M327 76 L365 76 L361 70 L331 70 Z" />
          <rect className={styles.box} x="330" y="76" width="32" height="24" rx="3" />
          <path className={styles.slot} d="M340 73 L352 73" />
        </g>
      )}
      <g className={styles.grass}>
        <path d="M14 96 l3 -6 l3 6 l3 -4" />
        <path d="M372 102 l3 -6 l3 6" />
      </g>
    </svg>
  )
}
