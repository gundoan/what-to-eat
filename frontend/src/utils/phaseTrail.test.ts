import { describe, expect, it } from 'vitest'
import type { RoomStatus } from '../types/room'
import { TRAIL_LABELS, trailOf } from './phaseTrail'

/** 다섯 칸의 상태만 뽑는다. 예: ['done', 'current', 'todo', 'todo', 'todo'] */
function states(status: RoomStatus) {
  return trailOf(status).map((step) => step.state)
}

/** 지금 칸의 이름 */
function currentLabel(status: RoomStatus) {
  return trailOf(status).find((step) => step.state === 'current')?.label
}

describe('trailOf: 방 상태 → 진행 단계 다섯 칸', () => {
  it('칸 이름은 모이기, 제안, 정리, 투표, 결정 순서다', () => {
    expect(trailOf('WAITING').map((step) => step.label)).toEqual(['모이기', '제안', '정리', '투표', '결정'])
  })

  it('대기 중에는 첫 칸이 지금 칸이고 나머지는 아직이다', () => {
    expect(states('WAITING')).toEqual(['current', 'todo', 'todo', 'todo', 'todo'])
  })

  it('제안 중에는 모이기를 지나 제안 칸에 있다', () => {
    expect(states('PROPOSING')).toEqual(['done', 'current', 'todo', 'todo', 'todo'])
  })

  it('메뉴 정리 중에는 정리 칸에 있다', () => {
    expect(states('MERGING')).toEqual(['done', 'done', 'current', 'todo', 'todo'])
  })

  it('투표 중에는 투표 칸에 있다', () => {
    expect(states('VOTING')).toEqual(['done', 'done', 'done', 'current', 'todo'])
  })

  it('재투표도 투표 칸이다(따로 칸을 만들지 않는다)', () => {
    expect(states('REVOTING')).toEqual(states('VOTING'))
    expect(currentLabel('REVOTING')).toBe('투표')
  })

  it('랜덤 선택은 결정 칸이다(투표를 건너뛰고 올 수도 있어서)', () => {
    expect(states('RANDOM_PICK')).toEqual(['done', 'done', 'done', 'done', 'current'])
    expect(currentLabel('RANDOM_PICK')).toBe('결정')
  })

  it('끝난 방은 결정 칸에 머물고, 건너뛴 정리와 투표도 지나온 칸으로 보인다', () => {
    // 메뉴가 하나만 남으면 정리와 투표 없이 바로 끝나지만, 칸은 앞에서부터 모두 지나온 것으로 그린다.
    expect(states('FINISHED')).toEqual(['done', 'done', 'done', 'done', 'current'])
  })

  it('어느 상태든 지금 칸은 딱 하나다', () => {
    const all: RoomStatus[] = ['WAITING', 'PROPOSING', 'MERGING', 'VOTING', 'REVOTING', 'RANDOM_PICK', 'FINISHED']
    for (const status of all) {
      expect(states(status).filter((state) => state === 'current')).toHaveLength(1)
      expect(trailOf(status)).toHaveLength(TRAIL_LABELS.length)
    }
  })
})
