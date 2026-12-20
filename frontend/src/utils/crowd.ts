/**
 * 방 화면의 캐릭터 무리를 계산한다. 화면을 그리는 코드와 떼어 두어서, 화면 없이 테스트한다.
 *
 * 캐릭터는 장식이다. 참여 인원만큼 나오지만 누가 어느 캐릭터인지는 정해져 있지 않다.
 * 모양과 색은 보는 사람의 브라우저가 무작위 값(씨앗)으로 정해서, 보는 사람마다 다르다(결정 74번).
 */

/** 캐릭터 세 가지: 만두, 조약돌, 떡 */
export const CHARACTER_KINDS = ['mandu', 'pebble', 'tteok'] as const
export type CharacterKind = (typeof CHARACTER_KINDS)[number]

/** 캐릭터 한 명의 색. 바탕색, 주름과 그림자색, 조약돌 몸 색 */
export type CharacterColors = { body: string; shade: string; stone: string }

/** 풍경 크기: 대기 화면의 큰 풍경, 다른 단계의 낮은 띠, 결과 화면의 큰 풍경(가운데에 그릇) */
export type SceneSize = 'large' | 'band' | 'result'

/** 풍경 그림의 크기(SVG 좌표). 화면에서는 폭에 맞춰 같은 비율로 늘고 준다 */
export const SCENE_BOX: Record<SceneSize, { width: number; height: number }> = {
  large: { width: 390, height: 230 },
  band: { width: 390, height: 110 },
  result: { width: 390, height: 230 },
}

/** 결과 화면에서 캐릭터가 서지 않는 가운데 폭의 절반. 이 안에는 그릇이 있다(그릇 폭 62) */
export const RESULT_CLEAR_HALF_WIDTH = 40

/** 캐릭터 그림 한 칸의 크기(SVG 좌표) */
export const CHARACTER_BOX = { width: 48, height: 56 }

/** 캐릭터가 설 자리. x, y는 발밑 가운데이고, scale은 뒷줄일수록 작다 */
export type Slot = { x: number; y: number; scale: number; row: number }

/** 줄마다 [발밑 높이, 크기, 옆 사람과의 간격, 자리 수]. 앞줄(아래)부터 적는다 */
type Row = readonly [y: number, scale: number, gap: number, count: number]

type Layout = {
  centerX: number
  rows: readonly Row[]
  /** 뒷줄이 얼마나 늦게 차는지. 클수록 앞줄 끝까지 먼저 채운 뒤에 뒷줄로 간다 */
  rowWeight: number
  /** 캐릭터를 세우지 않는 가운데 폭의 절반. 없으면 가운데부터 채운다 */
  clearHalfWidth?: number
}

const LAYOUTS: Record<SceneSize, Layout> = {
  // 8 + 9 + 10 + 11 + 12 = 50자리. 방 정원(50명)과 같다
  large: {
    centerX: 195,
    rows: [
      [226, 1, 42, 8],
      [202, 0.86, 36, 9],
      [182, 0.74, 31, 10],
      [166, 0.64, 27, 11],
      [152, 0.56, 24, 12],
    ],
    rowWeight: 1.35,
  },
  // 10 + 12 + 14 + 16 = 52자리. 오른쪽에 투표함이 있어서 가운데를 조금 왼쪽에 둔다
  band: {
    centerX: 180,
    rows: [
      [106, 0.78, 34, 10],
      [92, 0.64, 28, 12],
      [82, 0.54, 23, 14],
      [74, 0.46, 20, 16],
    ],
    rowWeight: 1.35,
  },
  // 가운데 그릇 자리를 비우고 6 + 6 + 8 + 8 + 8 + 10 + 12 = 58자리.
  // 그릇을 둘러싸고 모여 서도록, 앞줄 끝보다 뒷줄의 그릇 가까운 자리를 먼저 채운다(rowWeight가 작다)
  result: {
    centerX: 195,
    rows: [
      [226, 1, 42, 8],
      [202, 0.86, 36, 9],
      [182, 0.74, 31, 10],
      [166, 0.64, 27, 11],
      [152, 0.56, 24, 12],
      [140, 0.5, 21, 14],
      [130, 0.45, 19, 16],
    ],
    rowWeight: 0.4,
    clearHalfWidth: RESULT_CLEAR_HALF_WIDTH,
  },
}

/**
 * 캐릭터가 설 자리 목록을 만든다. 먼저 온 사람일수록 앞줄 가운데에 선다.
 * 자리는 줄을 맞춰 늘어놓되, 줄마다 조금씩 어긋나게 해서 손으로 그린 것처럼 보이게 한다.
 */
function buildSlots(size: SceneSize): Slot[] {
  const { centerX, rows, rowWeight, clearHalfWidth = 0 } = LAYOUTS[size]
  const slots: (Slot & { priority: number })[] = []
  rows.forEach(([y, scale, gap, count], row) => {
    for (let k = 0; k < count; k++) {
      const offset = (k - (count - 1) / 2) * gap
      if (Math.abs(offset) < clearHalfWidth) continue
      slots.push({
        // 늘 같은 모양으로 어긋나게 한다(-4~4, -2~2). 무작위로 하면 새로고침할 때마다 자리가 바뀐다
        x: centerX + offset + (((k * 37 + row * 11) % 9) - 4),
        y: y + (((k * 23 + row * 7) % 5) - 2),
        scale,
        row,
        // 가운데에서 멀수록, 뒷줄일수록 나중에 찬다
        priority: Math.abs(offset) / gap + row * rowWeight,
      })
    }
  })
  slots.sort((a, b) => a.priority - b.priority)
  return slots.map(({ x, y, scale, row }) => ({ x, y, scale, row }))
}

const SLOTS: Record<SceneSize, readonly Slot[]> = {
  large: buildSlots('large'),
  band: buildSlots('band'),
  result: buildSlots('result'),
}

/** 캐릭터가 설 자리 목록. 앞에 있는 자리일수록 먼저 온 사람이 선다 */
export function crowdSlots(size: SceneSize): readonly Slot[] {
  return SLOTS[size]
}

/** 정수 하나를 고르게 뒤섞는 해시. 같은 값을 넣으면 늘 같은 값이 나온다 */
function mix(value: number): number {
  let x = value
  x = Math.imul(x ^ (x >>> 16), 0x45d9f3b)
  x = Math.imul(x ^ (x >>> 16), 0x45d9f3b)
  return (x ^ (x >>> 16)) >>> 0
}

const ORDERS = [
  [0, 1, 2],
  [0, 2, 1],
  [1, 0, 2],
  [1, 2, 0],
  [2, 0, 1],
  [2, 1, 0],
] as const

/**
 * i번째 캐릭터의 모양. 세 명씩 묶어서, 묶음마다 세 가지가 한 번씩 나오게 섞는다.
 * 순서만 씨앗으로 정하므로, 한 가지 모양만 몰려 나오는 일이 없다.
 */
export function characterKind(index: number, seed: number): CharacterKind {
  const group = Math.floor(index / 3)
  const order = ORDERS[mix(seed ^ Math.imul(group + 1, 0x9e3779b1)) % ORDERS.length]
  return CHARACTER_KINDS[order[index % 3]]
}

/** 황금각. 색상환을 이만큼씩 돌면, 몇 명이 되든 가까운 색이 잘 나오지 않는다 */
const GOLDEN_ANGLE = 137.508

/**
 * i번째 캐릭터의 색. 색상(hue)은 황금각씩 돌리고, 밝기는 세 단계를 번갈아 쓴다.
 * oklch는 사람 눈에 같은 밝기로 보이게 맞춘 색 표기라, 노랑과 파랑이 똑같이 부드럽게 보인다.
 */
export function characterColors(index: number, seed: number): CharacterColors {
  const hue = Math.round((((seed % 360) + index * GOLDEN_ANGLE) % 360) * 10) / 10
  const step = (index * 2 + Math.floor(index / 3)) % 3
  const lightness = [0.85, 0.79, 0.9][step]
  const chroma = [0.085, 0.09, 0.07][step]
  return {
    body: `oklch(${lightness} ${chroma} ${hue})`,
    shade: `oklch(${(lightness - 0.22).toFixed(2)} 0.1 ${hue})`,
    stone: `oklch(${(lightness - 0.02).toFixed(2)} ${(chroma * 0.6).toFixed(3)} ${hue})`,
  }
}

/** 한꺼번에 여러 명이 들어오면 이 간격(초)으로 한 명씩 걸어 들어온다 */
export const WALK_STAGGER = 0.28
/** 걸어 들어오는 데 걸리는 시간(초). Scene.module.css의 walk-in 시간과 같다 */
export const WALK_DURATION = 2.4
/** 한꺼번에 아주 많이 들어와도, 이만큼 기다린 뒤에는 남은 사람이 함께 걸어온다 */
const MAX_STAGGER_STEPS = 9

/**
 * 참여 인원이 previous에서 next로 늘었을 때, 새로 온 캐릭터마다 걷기 시작할 때까지 기다릴 시간(초).
 * 참여 인원은 줄지 않지만, 줄어든 값이 와도 아무도 걷지 않는다.
 */
export function arrivals(previous: number, next: number): { index: number; delay: number }[] {
  const list: { index: number; delay: number }[] = []
  for (let index = previous; index < next; index++) {
    const order = index - previous
    list.push({ index, delay: Math.min(order, MAX_STAGGER_STEPS) * WALK_STAGGER })
  }
  return list
}

/** 씨앗을 저장할 곳. 브라우저의 sessionStorage와 같은 모양이다(테스트에서는 가짜를 넣는다) */
export type SeedStorage = Pick<Storage, 'getItem' | 'setItem'>

/**
 * 이 방에서 쓸 씨앗. 처음에는 무작위로 정하고 이 브라우저 탭에 저장해서, 새로고침해도 같은 모습이 보인다.
 * 서버에는 보내지 않는다. 저장소를 쓸 수 없는 브라우저에서는 매번 새로 정한다.
 */
export function crowdSeed(roomCode: string, storage: SeedStorage | undefined, random = Math.random): number {
  const key = `crowd-seed:${roomCode}`
  try {
    const saved = Number(storage?.getItem(key))
    if (Number.isInteger(saved) && saved > 0) return saved
  } catch {
    // 저장소를 읽을 수 없으면 새로 정한다
  }
  const seed = 1 + Math.floor(random() * 2_147_483_646)
  try {
    storage?.setItem(key, String(seed))
  } catch {
    // 저장하지 못해도 이번 화면에서는 쓴다
  }
  return seed
}
