import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { finishHint, mergeGuide, myMergeState } from '../../utils/merge'
import { HostNote } from '../layout/HostNote'
import { PhaseStatus } from '../layout/PhaseStatus'
import { MergeGroupList } from '../MergeGroupList'
import { MergeMenuList } from '../MergeMenuList'
import { Button } from '../ui/Button'
import layout from './PhaseLayout.module.css'

type Props = {
  room: RoomSnapshot
  me: Me
  actions: RoomActions
}

/**
 * 메뉴 정리 단계(코드 이름은 MERGING). 이름이 같은 메뉴는 이 단계가 열릴 때 이미 하나로 정리되어 있다.
 * 다른 메뉴가 더 마음에 들면 "이 메뉴로 하기"로 내 메뉴를 그 메뉴에 넣는다. 묻지 않고 바로 된다.
 * 상태 줄 → 내 처지 안내 → 남은 메뉴 → "정리 끝냄" → 정리 현황 → (방장이면) 방장 카드 순서로 쌓는다.
 * "정리 끝냄"은 남은 메뉴를 다 본 뒤에 누르도록 목록 바로 아래에 둔다.
 */
export function MergingPhase({ room, me, actions }: Props) {
  const deciding = myMergeState(me) === 'deciding'

  return (
    <section className={layout.phase}>
      <PhaseStatus room={room} />

      <p className={layout.notice}>{mergeGuide(me)}</p>

      <div className={layout.group}>
        <h2 className={layout.heading}>남은 메뉴</h2>
        <MergeMenuList
          menus={room.menus}
          myMenuId={me.menuId}
          targetIds={me.mergeTargetIds}
          onMergeInto={actions.mergeInto}
        />
      </div>

      {deciding && (
        <div className={layout.group}>
          <p className={layout.hint}>{finishHint(me)}</p>
          <Button variant="primary" onClick={actions.finishMerge}>
            정리 끝냄
          </Button>
        </div>
      )}

      <div className={layout.group}>
        <h2 className={layout.heading}>정리 현황</h2>
        <MergeGroupList groups={room.mergeGroups} />
      </div>

      {me.host && (
        <HostNote>
          <Button variant="quiet" onClick={actions.nextPhase}>
            다음 단계로
          </Button>
        </HostNote>
      )}
    </section>
  )
}
