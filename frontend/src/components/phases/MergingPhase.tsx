import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { Countdown } from '../Countdown'
import { MergeGroupList } from '../MergeGroupList'
import { MergeMenuList } from '../MergeMenuList'
import { MyMergeStatus } from '../MyMergeStatus'

type Props = {
  room: RoomSnapshot
  me: Me
  actions: RoomActions
}

/**
 * 메뉴 정리 단계(코드 이름은 MERGING). 이름이 같은 메뉴는 이 단계가 열릴 때 이미 하나로 정리되어 있다.
 * 다른 메뉴가 더 마음에 들면 "이 메뉴로 하기"로 내 메뉴를 그 메뉴에 넣는다. 묻지 않고 바로 된다.
 */
export function MergingPhase({ room, me, actions }: Props) {
  const hint = mergeHint(me)

  return (
    <section>
      <Countdown room={room} />
      <p>
        {room.participantCount}명 중 {room.doneCount}명 끝냄
      </p>

      <MyMergeStatus me={me} onFinish={actions.finishMerge} />

      <h2>정리 현황</h2>
      <MergeGroupList groups={room.mergeGroups} />

      <h2>남은 메뉴</h2>
      {hint && <p className="hint">{hint}</p>}
      <MergeMenuList
        menus={room.menus}
        myMenuId={me.menuId}
        targetIds={me.mergeTargetIds}
        onMergeInto={actions.mergeInto}
      />

      {me.host && (
        <button type="button" onClick={actions.nextPhase}>
          다음 단계로
        </button>
      )}
    </section>
  )
}

/** "이 메뉴로 하기"에 대한 안내. 메뉴가 없거나 정리를 끝냈으면 보여주지 않는다. */
function mergeHint(me: Me): string | null {
  if (me.menuId === null || me.done) return null
  if (me.menuJoined) {
    return '다른 메뉴가 내 메뉴로 들어와 있어서, 내 메뉴는 다른 메뉴로 옮길 수 없어요. 투표에서 마음에 드는 메뉴에 표를 주세요.'
  }
  if (me.mergeTargetIds.length === 0) {
    return '지금은 내 메뉴를 넣을 수 있는 다른 메뉴가 없어요.'
  }
  return '다른 메뉴가 더 마음에 들면 "이 메뉴로 하기"를 눌러요. 내 메뉴는 빠지고 그 메뉴가 남아요. 되돌릴 수 없어요.'
}
