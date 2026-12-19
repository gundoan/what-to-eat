import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { mergeGuide, myMergeState } from '../../utils/merge'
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
  // "이 메뉴로 하기"에 대한 안내. 메뉴가 없거나 정리를 끝냈으면 보여주지 않는다.
  const hint = myMergeState(me) === 'deciding' ? mergeGuide(me) : null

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
