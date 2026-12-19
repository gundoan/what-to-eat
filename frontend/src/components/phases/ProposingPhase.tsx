import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { HostNote } from '../layout/HostNote'
import { PhaseStatus } from '../layout/PhaseStatus'
import { MenuList } from '../MenuList'
import { ProposalForm } from '../ProposalForm'
import { Button } from '../ui/Button'
import layout from './PhaseLayout.module.css'

type Props = {
  room: RoomSnapshot
  me: Me
  actions: RoomActions
}

/** 제안 단계: 상태 줄 → 내 제안 → 제안된 메뉴 → (방장이면) 방장 카드 순서로 쌓는다. */
export function ProposingPhase({ room, me, actions }: Props) {
  const count = room.menus.length

  return (
    <section className={layout.phase}>
      <PhaseStatus room={room} />

      <ProposalForm me={me} onPropose={actions.propose} onAllGood={actions.allGood} />

      <div className={layout.group}>
        <h2 className={layout.heading}>제안된 메뉴{count > 0 && ` ${count}개`}</h2>
        <MenuList menus={room.menus} myMenuId={me.menuId} />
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
