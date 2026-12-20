import { describe, expect, it } from 'vitest'
import {
  CHARACTER_BOX,
  CHARACTER_KINDS,
  RESULT_CLEAR_HALF_WIDTH,
  SCENE_BOX,
  arrivals,
  characterColors,
  characterKind,
  crowdSeed,
  crowdSlots,
  type SeedStorage,
  type Slot,
} from './crowd'

const SEEDS = [1, 42, 123_456_789, 2_147_483_646]

describe('crowdSlots: 캐릭터가 설 자리', () => {
  it('큰 풍경에는 방 정원과 같은 50자리, 낮은 띠에는 50자리 이상이 있다', () => {
    expect(crowdSlots('large')).toHaveLength(50)
    expect(crowdSlots('band').length).toBeGreaterThanOrEqual(50)
  })

  it.each(['large', 'band', 'result'] as const)('%s: 두 캐릭터가 같은 자리에 서지 않는다', (size) => {
    const keys = crowdSlots(size).map((slot) => `${slot.x},${slot.y}`)
    expect(new Set(keys).size).toBe(keys.length)
  })

  it.each(['large', 'band', 'result'] as const)('%s: 모든 캐릭터가 풍경 안에 발을 딛고 선다', (size) => {
    const { width, height } = SCENE_BOX[size]
    for (const slot of crowdSlots(size)) {
      const half = (CHARACTER_BOX.width / 2) * slot.scale
      expect(slot.x - half).toBeGreaterThanOrEqual(0)
      expect(slot.x + half).toBeLessThanOrEqual(width)
      expect(slot.y).toBeLessThanOrEqual(height)
    }
  })

  it('먼저 온 두 사람은 앞줄 가운데에 선다', () => {
    const [first, second] = crowdSlots('large')
    expect(first.row).toBe(0)
    expect(second.row).toBe(0)
    expect(Math.abs(first.x - SCENE_BOX.large.width / 2)).toBeLessThan(30)
  })

  it('뒷줄일수록 작게 그린다', () => {
    const slots = crowdSlots('large')
    const scaleOfRow = (row: number) => slots.find((slot) => slot.row === row)!.scale
    expect(scaleOfRow(0)).toBeGreaterThan(scaleOfRow(1))
    expect(scaleOfRow(3)).toBeGreaterThan(scaleOfRow(4))
  })
})

describe('crowdSlots: 결과 화면에서 캐릭터가 설 자리', () => {
  const slots = crowdSlots('result')
  const center = SCENE_BOX.result.width / 2

  it('방 정원(50명)이 다 설 수 있다', () => {
    expect(slots.length).toBeGreaterThanOrEqual(50)
  })

  it('가운데 그릇 자리에는 아무도 서지 않는다', () => {
    for (const slot of slots) {
      expect(Math.abs(slot.x - center)).toBeGreaterThanOrEqual(RESULT_CLEAR_HALF_WIDTH)
    }
  })

  it('먼저 온 두 사람은 앞줄에서 그릇 양옆에 선다', () => {
    const [first, second] = slots
    expect(first.row).toBe(0)
    expect(second.row).toBe(0)
    expect(Math.sign(first.x - center)).not.toBe(Math.sign(second.x - center))
    expect(Math.abs(first.x - center)).toBeLessThan(70)
  })

  it('뒷줄의 그릇 가까운 자리가 앞줄 끝자리보다 먼저 찬다(그릇 둘레에 모여 선다)', () => {
    const order = (match: (slot: Slot) => boolean) => slots.findIndex(match)
    const nearBowlInRow2 = order((slot) => slot.row === 2 && Math.abs(slot.x - center) < 55)
    const frontRowEnd = order((slot) => slot.row === 0 && Math.abs(slot.x - center) > 140)
    expect(nearBowlInRow2).toBeLessThan(frontRowEnd)
  })
})

describe('characterKind: 캐릭터 모양', () => {
  it.each(SEEDS)('씨앗 %i: 세 명씩 묶으면 묶음마다 세 가지가 한 번씩 나온다', (seed) => {
    for (let group = 0; group < 17; group++) {
      const kinds = [0, 1, 2].map((k) => characterKind(group * 3 + k, seed))
      expect(new Set(kinds)).toEqual(new Set(CHARACTER_KINDS))
    }
  })

  it('같은 씨앗이면 늘 같은 모양이다(새로고침해도 같은 모습)', () => {
    const first = Array.from({ length: 50 }, (_, i) => characterKind(i, 42))
    const again = Array.from({ length: 50 }, (_, i) => characterKind(i, 42))
    expect(again).toEqual(first)
  })

  it('씨앗이 다르면 섞인 순서가 달라진다(보는 사람마다 다른 모습)', () => {
    const looks = SEEDS.map((seed) => Array.from({ length: 30 }, (_, i) => characterKind(i, seed)).join())
    expect(new Set(looks).size).toBeGreaterThan(1)
  })
})

describe('characterColors: 캐릭터 색', () => {
  /** 색상환에서 두 색상(hue)이 떨어진 정도(0~180도) */
  const hueOf = (color: string) => Number(color.match(/oklch\(\S+ \S+ (\S+)\)/)![1])
  const distance = (a: number, b: number) => Math.min(Math.abs(a - b), 360 - Math.abs(a - b))

  it.each(SEEDS)('씨앗 %i: 바로 다음 사람과는 색상이 100도 넘게 떨어져 있다', (seed) => {
    for (let i = 0; i < 49; i++) {
      const gap = distance(hueOf(characterColors(i, seed).body), hueOf(characterColors(i + 1, seed).body))
      expect(gap).toBeGreaterThan(100)
    }
  })

  it('50명 모두 색이 다르다', () => {
    const bodies = Array.from({ length: 50 }, (_, i) => characterColors(i, 7).body)
    expect(new Set(bodies).size).toBe(50)
  })

  it('바탕, 그림자, 조약돌 색을 모두 oklch로 준다', () => {
    const colors = characterColors(3, 42)
    for (const value of Object.values(colors)) expect(value).toMatch(/^oklch\([\d.]+ [\d.]+ [\d.]+\)$/)
  })
})

describe('arrivals: 새로 온 캐릭터가 걸어 들어오는 순서', () => {
  it('새로 온 사람만, 한 명씩 0.28초 간격으로 걸어 들어온다', () => {
    expect(arrivals(3, 5)).toEqual([
      { index: 3, delay: 0 },
      { index: 4, delay: 0.28 },
    ])
  })

  it('사람 수가 그대로이거나 줄면 아무도 걷지 않는다', () => {
    expect(arrivals(5, 5)).toEqual([])
    expect(arrivals(5, 3)).toEqual([])
  })

  it('한꺼번에 많이 들어와도 2.52초 넘게 기다리지 않는다', () => {
    const delays = arrivals(1, 50).map((arrival) => arrival.delay)
    expect(delays).toHaveLength(49)
    expect(Math.max(...delays)).toBeCloseTo(2.52)
  })
})

describe('crowdSeed: 방마다 쓰는 씨앗', () => {
  function memoryStorage(): SeedStorage & { data: Map<string, string> } {
    const data = new Map<string, string>()
    return { data, getItem: (key) => data.get(key) ?? null, setItem: (key, value) => void data.set(key, value) }
  }

  it('처음에는 새로 정해서 저장하고, 다음에는 저장한 값을 쓴다', () => {
    const storage = memoryStorage()
    const first = crowdSeed('Room123456', storage, () => 0.5)
    expect(storage.data.get('crowd-seed:Room123456')).toBe(String(first))
    expect(crowdSeed('Room123456', storage, () => 0.9)).toBe(first)
  })

  it('방이 다르면 씨앗도 따로 정한다', () => {
    const storage = memoryStorage()
    const a = crowdSeed('RoomAAAAAA', storage, () => 0.1)
    const b = crowdSeed('RoomBBBBBB', storage, () => 0.7)
    expect(a).not.toBe(b)
  })

  it('저장소를 쓸 수 없어도 씨앗을 준다', () => {
    const broken: SeedStorage = {
      getItem: () => {
        throw new Error('막힘')
      },
      setItem: () => {
        throw new Error('막힘')
      },
    }
    expect(crowdSeed('Room123456', broken, () => 0.5)).toBeGreaterThan(0)
    expect(crowdSeed('Room123456', undefined, () => 0.5)).toBeGreaterThan(0)
  })
})
