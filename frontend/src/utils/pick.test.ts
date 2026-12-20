import { describe, expect, it } from 'vitest'
import { NO_LIMIT } from './duration'
import { pickTimeRule, randomPickReason, showPickTurn } from './pick'

const LIMITED = { proposalSeconds: 300, mergeSeconds: 300, voteSeconds: 300, randomPickSeconds: 60 }
const NO_LIMIT_PICK = { ...LIMITED, randomPickSeconds: NO_LIMIT }
const ENDS_AT = '2026-12-20T12:00:00Z'

describe('pickTimeRule: 뽑힌 사람에게 걸린 시간 규칙', () => {
  it('끝나는 시각이 있으면, 시간 안에 정하지 않을 때 다른 사람이 뽑힌다(limited)', () => {
    expect(pickTimeRule({ phaseDurations: LIMITED, phaseEndsAt: ENDS_AT })).toBe('limited')
  })

  it('시간 제한이 있었는데 끝나는 시각이 없으면, 모두 한 번씩 뽑혀서 다시 뽑기를 멈춘 것이다(stopped)', () => {
    expect(pickTimeRule({ phaseDurations: LIMITED, phaseEndsAt: null })).toBe('stopped')
  })

  it('방장이 랜덤 선택을 "제한 없음"으로 정했으면 noLimit이다(끝나는 시각도 없다)', () => {
    expect(pickTimeRule({ phaseDurations: NO_LIMIT_PICK, phaseEndsAt: null })).toBe('noLimit')
  })
})

describe('randomPickReason: 랜덤 선택으로 넘어온 까닭', () => {
  it('메뉴가 하나도 없으면 아무도 제안하지 않은 것이다', () => {
    expect(randomPickReason(0)).toBe('아무도 메뉴를 제안하지 않아서')
  })

  it('메뉴가 있으면 투표에서 아무도 표를 내지 않은 것이다', () => {
    expect(randomPickReason(1)).toBe('아무도 투표하지 않아서')
    expect(randomPickReason(3)).toBe('아무도 투표하지 않아서')
  })
})

describe('showPickTurn: 방장에게 몇 번째 뽑기인지 보여줄지', () => {
  it('첫 번째 뽑기와 랜덤 선택이 아닐 때(null)는 보여주지 않는다', () => {
    expect(showPickTurn(null)).toBe(false)
    expect(showPickTurn(1)).toBe(false)
  })

  it('두 번째 뽑기부터 보여준다', () => {
    expect(showPickTurn(2)).toBe(true)
    expect(showPickTurn(5)).toBe(true)
  })
})
