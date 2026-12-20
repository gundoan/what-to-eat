import { useState, type CSSProperties, type ReactNode } from 'react'
import {
  CHARACTER_BOX,
  SCENE_BOX,
  WALK_DURATION,
  arrivals,
  characterColors,
  characterKind,
  crowdSlots,
  type SceneSize,
  type Slot,
} from '../../utils/crowd'
import { Character } from './Character'
import { BandLandscape, LargeLandscape, ResultLandscape } from './Landscape'
import styles from './Scene.module.css'

type Props = {
  /** large: 대기 화면의 큰 풍경, band: 다른 단계의 낮은 띠, result: 결과 화면의 큰 풍경(가운데에 그릇) */
  size: SceneSize
  /** 참여 인원. 이만큼 캐릭터가 나온다 */
  count: number
  /** 캐릭터 모양과 색을 정하는 무작위 값. 방마다, 보는 사람마다 다르다 */
  seed: number
  /** 띠 오른쪽에 투표함을 그린다(투표, 재투표) */
  ballotBox?: boolean
  /** 풍경 왼쪽 위에 올릴 내용(낮은 띠에서는 참여 인원) */
  children?: ReactNode
  /** 결과 화면에서 그릇 위쪽 가운데에 올릴 리본(결정된 메뉴). 캐릭터보다 위에 보인다 */
  banner?: ReactNode
}

/** CSS 변수(--이름)도 넣을 수 있는 style */
type StyleWithVars = CSSProperties & Record<`--${string}`, string>

/**
 * 방 화면 위쪽의 풍경과 캐릭터 무리. 캐릭터는 장식이라 화면 낭독기는 읽지 않는다.
 * 이 화면을 연 뒤에 새로 들어온 사람의 캐릭터만 오솔길 쪽에서 걸어 들어온다.
 * 결과 화면에서는 캐릭터가 그릇 둘레에 서서, 뚜껑이 열리면 세 번 깡충 뛴다.
 */
export function Scene({ size, count, seed, ballotBox = false, children, banner }: Props) {
  const walkDelays = useWalkDelays(count)
  const slots = crowdSlots(size)
  const shown = Math.min(count, slots.length)

  return (
    <div className={`${styles.scene} ${styles[size]}`}>
      {size === 'large' && <LargeLandscape />}
      {size === 'band' && <BandLandscape ballotBox={ballotBox} />}
      {size === 'result' && <ResultLandscape />}
      <div className={styles.crowd} aria-hidden="true">
        {slots.slice(0, shown).map((slot, index) => {
          const walkDelay = walkDelays.get(index)
          const walking = walkDelay !== undefined
          return (
            <div
              key={index}
              className={`${styles.spot} ${walking ? styles.walking : ''}`}
              style={spotStyle(slot, size, index, walkDelay)}
            >
              <div className={styles.figure}>
                <Character kind={characterKind(index, seed)} colors={characterColors(index, seed)} walking={walking} />
              </div>
            </div>
          )
        })}
      </div>
      {children && <div className={styles.overlay}>{children}</div>}
      {banner && <div className={styles.banner}>{banner}</div>}
    </div>
  )
}

/**
 * 캐릭터 칸의 위치와 크기. 풍경 크기에 대한 비율(%)로 정해서, 화면 폭이 달라도 풍경과 함께 늘고 준다.
 * 뒷줄은 작게(scale) 그리고, 앞줄이 뒷줄을 가리도록 겹치는 순서(z-index)를 높인다.
 */
function spotStyle(slot: Slot, size: SceneSize, index: number, walkDelay: number | undefined): StyleWithVars {
  const box = SCENE_BOX[size]
  const width = CHARACTER_BOX.width * slot.scale
  const height = CHARACTER_BOX.height * slot.scale
  return {
    left: `${((slot.x - width / 2) / box.width) * 100}%`,
    top: `${((slot.y - height) / box.height) * 100}%`,
    width: `${(width / box.width) * 100}%`,
    height: `${(height / box.height) * 100}%`,
    zIndex: 10 - slot.row,
    '--walk-delay': `${walkDelay ?? 0}s`,
    // 걸어 온 캐릭터는 도착한 뒤에 숨쉬기 시작한다. 처음부터 있던 캐릭터는 저마다 다른 때부터 숨 쉬는 중인 것처럼 보이게 한다
    '--idle-delay': walkDelay === undefined ? `${-((index * 0.83) % 3.6).toFixed(2)}s` : `${walkDelay + WALK_DURATION}s`,
  }
}

/**
 * 이 화면을 연 뒤에 새로 들어온 캐릭터마다, 걷기 시작할 때까지 기다릴 시간(초).
 * 처음 화면을 열 때 이미 있던 사람은 목록에 없어서 걷지 않는다(새로고침할 때마다 줄지어 걸어오지 않게).
 */
function useWalkDelays(count: number): ReadonlyMap<number, number> {
  const [walks, setWalks] = useState(() => ({ seen: count, delays: new Map<number, number>() }))
  // 참여 인원이 늘었으면 바로 기록한다. 렌더링 중에 state를 고치는 React의 방법이다(이전 값과 비교해서 바뀔 때만)
  if (count > walks.seen) {
    const delays = new Map(walks.delays)
    for (const { index, delay } of arrivals(walks.seen, count)) delays.set(index, delay)
    setWalks({ seen: count, delays })
  }
  return walks.delays
}
