import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { HostNote } from '../layout/HostNote'
import { PhaseStatus } from '../layout/PhaseStatus'
import { MenuList } from '../MenuList'
import { ProposalForm } from '../ProposalForm'
import { Button } from '../ui/Button'

type Props = {
  room: RoomSnapshot
  me: Me
  actions: RoomActions
}

export function ProposingPhase({ room, me, actions }: Props) {
  return (
    <section>
      <PhaseStatus room={room} />

      <ProposalForm me={me} onPropose={actions.propose} onAllGood={actions.allGood} />

      <h2>제안된 메뉴</h2>
      <MenuList menus={room.menus} myMenuId={me.menuId} />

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
