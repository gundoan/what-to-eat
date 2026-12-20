import { describe, expect, it } from 'vitest'
import type { MenuScore, ResultReason } from '../types/room'
import { bannerSize, decidedRow, isRevoted } from './result'

function score(name: string, plus: number, minus: number): MenuScore {
  return { menu: { id: name, name }, plus, minus, total: plus - minus }
}

const firstVote = [score('김치찌개', 1, 0), score('돈까스', 1, 0), score('라면', 0, 1)]
const revote = [score('김치찌개', 2, 0), score('돈까스', 0, 0)]
const result = (name: string, reason: ResultReason) => ({ name, reason })

describe('isRevoted: 재투표를 거쳐 정해졌는지', () => {
  it('재투표로 정했거나 재투표 뒤 무작위로 정했으면 그렇다', () => {
    expect(isRevoted('REVOTE')).toBe(true)
    expect(isRevoted('REVOTE_RANDOM')).toBe(true)
  })

  it('메뉴가 하나뿐, 첫 투표, 뽑힌 사람이 정함은 아니다', () => {
    expect(isRevoted('ONLY_MENU')).toBe(false)
    expect(isRevoted('VOTE')).toBe(false)
    expect(isRevoted('PICKED')).toBe(false)
  })
})

describe('decidedRow: 점수표에서 "결정"을 붙일 곳', () => {
  it('첫 투표로 정했으면 첫 투표 표의 그 메뉴다', () => {
    expect(decidedRow(result('김치찌개', 'VOTE'), firstVote, [])).toEqual({ table: 'vote', name: '김치찌개' })
  })

  it('재투표로 정했으면 재투표 표의 그 메뉴다(동점이던 첫 투표 표에는 붙이지 않는다)', () => {
    expect(decidedRow(result('김치찌개', 'REVOTE'), firstVote, revote)).toEqual({ table: 'revote', name: '김치찌개' })
  })

  it('재투표에서도 동점이라 무작위로 정했으면 재투표 표다', () => {
    expect(decidedRow(result('돈까스', 'REVOTE_RANDOM'), firstVote, revote)).toEqual({ table: 'revote', name: '돈까스' })
  })

  it('재투표에서 아무도 표를 내지 않아 재투표 표가 없으면, 동점이던 첫 투표 표에 붙인다', () => {
    expect(decidedRow(result('돈까스', 'REVOTE_RANDOM'), firstVote, [])).toEqual({ table: 'vote', name: '돈까스' })
  })

  it('메뉴가 하나뿐이었으면 붙이지 않는다', () => {
    expect(decidedRow(result('김치찌개', 'ONLY_MENU'), [], [])).toBeNull()
  })

  it('뽑힌 사람이 정했으면, 고른 메뉴가 첫 투표 표에 있어도 붙이지 않는다(표가 정한 것이 아니다)', () => {
    expect(decidedRow(result('김치찌개', 'PICKED'), firstVote, [])).toBeNull()
  })

  it('표에 결정된 메뉴가 없으면 붙이지 않는다', () => {
    expect(decidedRow(result('피자', 'VOTE'), firstVote, [])).toBeNull()
  })
})

describe('bannerSize: 리본에 쓸 메뉴 이름 크기', () => {
  it('한글 6자까지는 크게, 8자까지는 조금 작게 쓴다', () => {
    expect(bannerSize('김치찌개')).toBe('large')
    expect(bannerSize('가나다라마바')).toBe('large')
    expect(bannerSize('로제떡볶이세트')).toBe('medium')
    expect(bannerSize('치즈불닭볶음면세')).toBe('medium')
  })

  it('띄어쓰기 없는 9자는 한 줄에 들지 않아서 작게 쓴다', () => {
    expect(bannerSize('로제떡볶이세트메뉴')).toBe('small')
  })

  it('16자까지는 작게, 그보다 길면(가장 긴 30자까지) 가장 작게 쓴다', () => {
    expect(bannerSize('할매집 얼큰 순두부찌개 정식')).toBe('small')
    expect(bannerSize('가'.repeat(16))).toBe('small')
    expect(bannerSize('가'.repeat(17))).toBe('tiny')
    expect(bannerSize('가'.repeat(30))).toBe('tiny')
  })

  it('영어 소문자, 숫자, 띄어쓰기는 한글보다 좁게 센다', () => {
    expect(bannerSize('Margherita')).toBe('medium')
    expect(bannerSize('포테이토 피자')).toBe('medium')
    expect(bannerSize('PotatoCheeseCrustPizzaSupreme1')).toBe('tiny')
  })

  it('그림 문자(이모지)는 한글보다 넓게 센다', () => {
    expect(bannerSize('🍕🍕')).toBe('large')
    expect(bannerSize('🍕🍕🍕')).toBe('medium')
    expect(bannerSize('🍕🍕🍕🍕')).toBe('small')
  })
})
