import type { Me } from '../types/room'

/**
 * 메뉴 정리 단계(코드 이름 MERGING)에서 내 처지.
 * - noMenu: 메뉴를 내지 않았다.
 * - mergedInto: 내 메뉴가 다른 메뉴로 정리됐다(이름이 같아서, 또는 내가 "이 메뉴로 하기"를 해서).
 * - done: "정리 끝냄"을 눌렀다.
 * - deciding: 아직 정하는 중이다. "이 메뉴로 하기"나 "정리 끝냄"을 할 수 있다.
 * 메뉴가 없는 사람은 서버가 처음부터 끝낸 것(done)으로 보지만, 왜 할 일이 없는지 알려 주려고 먼저 가린다.
 */
export type MyMergeState = 'noMenu' | 'mergedInto' | 'done' | 'deciding'

export function myMergeState(me: Me): MyMergeState {
  if (me.proposal === null) return 'noMenu'
  if (me.mergedInto !== null) return 'mergedInto'
  if (me.done) return 'done'
  return 'deciding'
}

/** 메뉴 정리 화면에서 나에게 보여줄 안내. 정하는 중이면 "이 메뉴로 하기"를 할 수 있는지에 따라 다르다. */
export function mergeGuide(me: Me): string {
  switch (myMergeState(me)) {
    case 'noMenu':
      return '메뉴를 내지 않아서 할 일이 없어요. 투표를 기다려 주세요.'
    case 'mergedInto':
      return `내 메뉴(${me.proposal})가 '${me.mergedInto}'(으)로 정리됐어요. 투표만 하면 돼요.`
    case 'done':
      return '정리를 끝냈어요. 다른 사람을 기다리는 중이에요.'
    case 'deciding':
      if (me.menuJoined) {
        return '다른 메뉴가 내 메뉴로 들어와 있어서, 내 메뉴는 다른 메뉴로 옮길 수 없어요. 투표에서 마음에 드는 메뉴에 표를 주세요.'
      }
      if (me.mergeTargetIds.length === 0) {
        return '지금은 내 메뉴를 넣을 수 있는 다른 메뉴가 없어요.'
      }
      return '다른 메뉴가 더 마음에 들면 "이 메뉴로 하기"를 눌러요. 내 메뉴는 빠지고 그 메뉴가 남아요. 되돌릴 수 없어요.'
  }
}

/**
 * "정리 끝냄" 버튼 위의 짧은 안내. 정하는 중(deciding)인 사람에게만 보인다.
 * 아직 내 메뉴를 다른 메뉴로 옮길 수 있으면 "더 옮길 생각이 없으면", 옮길 수 없으면(다른 메뉴가 내 메뉴로 들어와 있으면)
 * 옮길 일이 없으니 "다 봤으면"이라고 한다.
 */
export function finishHint(me: Me): string {
  const canMove = !me.menuJoined && me.mergeTargetIds.length > 0
  return canMove ? '더 옮길 생각이 없으면 눌러 주세요.' : '다 봤으면 눌러 주세요.'
}
