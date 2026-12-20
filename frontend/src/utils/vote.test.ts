import { describe, expect, it } from 'vitest'
import { ballotItems, MAX_VOTES, toggleVote, toVotes, type DraftPoints } from './vote'

describe('toggleVote: 투표지에서 버튼 하나를 눌렀을 때', () => {
  it('한 사람이 낼 수 있는 표는 2표다', () => {
    expect(MAX_VOTES).toBe(2)
  })

  it('빈 투표지에서 고르면 그 메뉴에 표가 생긴다', () => {
    expect(toggleVote({}, 'kimchi', 1)).toEqual({ kimchi: 1 })
  })

  it('같은 버튼을 다시 누르면 그 표를 취소한다', () => {
    expect(toggleVote({ kimchi: 1 }, 'kimchi', 1)).toEqual({})
  })

  it('이미 고른 메뉴의 반대 버튼을 누르면 +1과 -1을 바꾼다(한 메뉴에 2표가 되지 않는다)', () => {
    expect(toggleVote({ kimchi: 1 }, 'kimchi', -1)).toEqual({ kimchi: -1 })
  })

  it('+1 두 개, -1 두 개, 하나씩 섞기 모두 된다', () => {
    expect(toggleVote({ kimchi: 1 }, 'ramen', 1)).toEqual({ kimchi: 1, ramen: 1 })
    expect(toggleVote({ kimchi: -1 }, 'ramen', -1)).toEqual({ kimchi: -1, ramen: -1 })
    expect(toggleVote({ kimchi: 1 }, 'ramen', -1)).toEqual({ kimchi: 1, ramen: -1 })
  })

  it('2표를 다 쓰면 세 번째 메뉴는 고를 수 없다(3표째는 막는다)', () => {
    const full: DraftPoints = { kimchi: 1, ramen: -1 }
    expect(toggleVote(full, 'pizza', 1)).toBe(full)
    expect(toggleVote(full, 'pizza', -1)).toBe(full)
  })

  it('2표를 다 쓴 뒤에도 이미 고른 메뉴의 표는 바꾸거나 취소할 수 있다', () => {
    const full: DraftPoints = { kimchi: 1, ramen: -1 }
    expect(toggleVote(full, 'ramen', 1)).toEqual({ kimchi: 1, ramen: 1 })
    expect(toggleVote(full, 'kimchi', 1)).toEqual({ ramen: -1 })
  })

  it('원래 투표지는 바꾸지 않고 새 투표지를 돌려준다(화면 상태를 직접 고치지 않게)', () => {
    const before: DraftPoints = { kimchi: 1 }
    toggleVote(before, 'kimchi', -1)
    toggleVote(before, 'ramen', 1)
    toggleVote(before, 'kimchi', 1)
    expect(before).toEqual({ kimchi: 1 })
  })
})

describe('toVotes: 고른 표를 서버에 보낼 모양으로', () => {
  it('메뉴 번호와 점수의 목록으로 바꾼다', () => {
    expect(toVotes({ kimchi: 1, ramen: -1 })).toEqual([
      { menuId: 'kimchi', point: 1 },
      { menuId: 'ramen', point: -1 },
    ])
  })

  it('고른 표가 없으면 빈 목록이다(이때는 제출 버튼이 막힌다)', () => {
    expect(toVotes({})).toEqual([])
  })
})

describe('ballotItems: 내가 낸 표에 메뉴 이름을 붙인다', () => {
  const menus = [
    { id: 'kimchi', name: '김치찌개' },
    { id: 'ramen', name: '라면' },
  ]

  it('메뉴 번호로 이름을 찾아 붙이고, 낸 순서를 지킨다', () => {
    expect(
      ballotItems(
        [
          { menuId: 'ramen', point: -1 },
          { menuId: 'kimchi', point: 1 },
        ],
        menus,
      ),
    ).toEqual([
      { menuId: 'ramen', name: '라면', point: -1 },
      { menuId: 'kimchi', name: '김치찌개', point: 1 },
    ])
  })

  it('메뉴 목록에서 찾지 못한 메뉴는 "(사라진 메뉴)"로 쓴다', () => {
    expect(ballotItems([{ menuId: 'pizza', point: 1 }], menus)).toEqual([
      { menuId: 'pizza', name: '(사라진 메뉴)', point: 1 },
    ])
  })
})
