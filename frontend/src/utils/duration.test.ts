import { describe, expect, it } from 'vitest'
import { formatClock } from './duration'

describe('formatClock: 남은 시간을 시계처럼', () => {
  it('초는 늘 두 자리로 쓴다', () => {
    expect(formatClock(0)).toBe('0:00')
    expect(formatClock(5)).toBe('0:05')
    expect(formatClock(65)).toBe('1:05')
  })

  it('딱 나누어떨어지는 분도 "분:00"으로 쓴다', () => {
    expect(formatClock(300)).toBe('5:00')
  })

  it('가장 긴 단계 시간(60분)은 시간으로 바꾸지 않고 "60:00"으로 쓴다', () => {
    expect(formatClock(3600)).toBe('60:00')
  })
})
