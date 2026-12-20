import { describe, expect, it } from 'vitest'
import type { Me } from '../types/room'
import { finishHint, mergeGuide, myMergeState } from './merge'

/** 메뉴 정리 단계에서 메뉴(김치찌개)가 남아 있고, 라면으로 옮길 수 있는 참여자. 경우마다 필요한 값만 바꾼다 */
function me(overrides: Partial<Me> = {}): Me {
  return {
    host: false,
    proposal: '김치찌개',
    allGood: false,
    menuId: 'kimchi',
    mergedInto: null,
    menuJoined: false,
    mergeTargetIds: ['ramen'],
    ballot: null,
    picking: false,
    done: false,
    ...overrides,
  }
}

/** 메뉴를 내지 않은 사람. 서버는 처음부터 끝낸 것으로 본다 */
const noMenu = me({ proposal: null, menuId: null, mergeTargetIds: [], done: true })
/** 내 메뉴가 제육볶음으로 정리된 사람. 메뉴가 없어져서 서버는 끝낸 것으로 본다 */
const merged = me({ menuId: null, mergedInto: '제육볶음', mergeTargetIds: [], done: true })
/** "정리 끝냄"을 누른 사람 */
const finished = me({ done: true, mergeTargetIds: [] })

describe('myMergeState: 메뉴 정리 단계에서 내 처지', () => {
  it('메뉴를 내지 않았으면 noMenu다(서버가 끝낸 것으로 봐도 먼저 가린다)', () => {
    expect(myMergeState(noMenu)).toBe('noMenu')
  })

  it('내 메뉴가 다른 메뉴로 정리됐으면 mergedInto다', () => {
    expect(myMergeState(merged)).toBe('mergedInto')
  })

  it('"정리 끝냄"을 눌렀으면 done이다', () => {
    expect(myMergeState(finished)).toBe('done')
  })

  it('메뉴가 남아 있고 아직 끝내지 않았으면 정하는 중(deciding)이다', () => {
    expect(myMergeState(me())).toBe('deciding')
    expect(myMergeState(me({ menuJoined: true, mergeTargetIds: [] }))).toBe('deciding')
  })
})

describe('mergeGuide: 나에게 보여줄 안내', () => {
  it('메뉴가 없으면 할 일이 없으니 투표를 기다리라고 한다', () => {
    expect(mergeGuide(noMenu)).toBe('메뉴를 내지 않아서 할 일이 없어요. 투표를 기다려 주세요.')
  })

  it('정리됐으면 내 메뉴와 들어간 메뉴의 이름을 알려준다', () => {
    expect(mergeGuide(merged)).toBe("내 메뉴(김치찌개)가 '제육볶음'(으)로 정리됐어요. 투표만 하면 돼요.")
  })

  it('끝냈으면 다른 사람을 기다리는 중이라고 한다', () => {
    expect(mergeGuide(finished)).toBe('정리를 끝냈어요. 다른 사람을 기다리는 중이에요.')
  })

  it('다른 메뉴가 들어와 있으면, 넣을 곳이 없다는 말보다 옮길 수 없는 까닭을 먼저 알려준다', () => {
    expect(mergeGuide(me({ menuJoined: true, mergeTargetIds: [] }))).toBe(
      '다른 메뉴가 내 메뉴로 들어와 있어서, 내 메뉴는 다른 메뉴로 옮길 수 없어요. 투표에서 마음에 드는 메뉴에 표를 주세요.',
    )
  })

  it('넣을 수 있는 메뉴가 없으면 그렇다고 한다', () => {
    expect(mergeGuide(me({ mergeTargetIds: [] }))).toBe('지금은 내 메뉴를 넣을 수 있는 다른 메뉴가 없어요.')
  })

  it('넣을 수 있으면 "이 메뉴로 하기"를 알려주고, 되돌릴 수 없다는 것을 미리 말한다', () => {
    const guide = mergeGuide(me())
    expect(guide).toContain('"이 메뉴로 하기"')
    expect(guide).toContain('되돌릴 수 없어요')
  })
})

describe('finishHint: "정리 끝냄" 위의 안내', () => {
  it('아직 옮길 수 있으면 더 옮길 생각이 없을 때 누르라고 한다', () => {
    expect(finishHint(me())).toBe('더 옮길 생각이 없으면 눌러 주세요.')
  })

  it('다른 메뉴가 내 메뉴로 들어와서 옮길 수 없으면, 다 봤으면 누르라고 한다', () => {
    expect(finishHint(me({ menuJoined: true, mergeTargetIds: [] }))).toBe('다 봤으면 눌러 주세요.')
  })

  it('넣을 수 있는 메뉴가 없어도 옮길 일이 없으니 다 봤으면 누르라고 한다', () => {
    expect(finishHint(me({ mergeTargetIds: [] }))).toBe('다 봤으면 눌러 주세요.')
  })
})
