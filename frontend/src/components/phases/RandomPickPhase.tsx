import type { RoomActions, RoomSnapshot } from '../../hooks/useRoom'
import type { Me } from '../../types/room'
import { pickTimeRule, randomPickReason, showPickTurn, type PickTimeRule } from '../../utils/pick'
import { HostNote } from '../layout/HostNote'
import { PhaseStatus } from '../layout/PhaseStatus'
import { PickForm } from '../PickForm'
import { Button } from '../ui/Button'
import { DiceIcon } from '../ui/Icons'
import layout from './PhaseLayout.module.css'
import styles from './RandomPickPhase.module.css'

type Props = {
  room: RoomSnapshot
  me: Me
  actions: RoomActions
}

/** 뽑히지 않은 사람에게 보이는 안내 */
const WAITING_TEXT: Record<PickTimeRule, string> = {
  limited: '누군가 뽑혀서 메뉴를 정하고 있어요. 시간 안에 정하지 않으면 다른 사람이 뽑혀요.',
  stopped: '누군가 뽑혀서 메뉴를 정하고 있어요. 모두 한 번씩 뽑혀서, 이제는 자동으로 다시 뽑지 않아요.',
  noLimit: '누군가 뽑혀서 메뉴를 정하고 있어요.',
}

/**
 * 랜덤 선택: 아무도 메뉴를 내지 않았거나 아무도 투표하지 않았을 때. 서버가 참여자 중 한 명을 무작위로 뽑고, 그 사람이 정한다.
 * 상태 줄(남은 시간) → 왜 뽑았는지 → 뽑힌 사람의 정하기 카드나 기다리는 카드 → (방장이면) 방장 카드 순서로 쌓는다.
 *
 * 누가 뽑혔는지는 뽑힌 본인만 안다(me.picking). 시간 안에 정하지 않으면 서버가 다른 사람을 다시 뽑는다.
 * 모두 한 번씩 뽑힌 뒤에는 자동으로 다시 뽑지 않고, 방장이 "다른 사람 뽑기"를 눌러야 처음부터 다시 뽑는다.
 * 방장이 랜덤 선택을 "제한 없음"으로 정했으면 처음부터 자동으로 다시 뽑지 않는다(다시 뽑기는 "다른 사람 뽑기"로만).
 * 몇 번째 뽑기인지는 방장에게만 보여준다. 누가 뽑혔는지는 비밀이라 방장 화면은 다시 뽑아도 거의 그대로여서,
 * 숫자가 없으면 "다른 사람 뽑기"가 됐는지 알 수 없어 또 누르게 된다. 다른 사람에게는 필요 없는 정보라 뺐다.
 */
export function RandomPickPhase({ room, me, actions }: Props) {
  const why = randomPickReason(room.menus.length)
  const timeRule = pickTimeRule(room)

  return (
    <section className={layout.phase}>
      {/* 뽑힌 한 사람만 할 일이 있어서 끝낸 사람 수는 없다. 자동으로 다시 뽑기를 멈췄으면 남은 시간도 없어서 상태 줄을 감춘다 */}
      {timeRule !== 'stopped' && <PhaseStatus room={room} showDone={false} />}

      <p className={layout.notice}>{why}, 랜덤으로 뽑힌 한 사람이 메뉴를 정해요. 누가 뽑혔는지는 비밀이에요.</p>

      {me.picking ? (
        <PickForm menus={room.menus} timeRule={timeRule} onDecide={actions.decidePick} />
      ) : (
        <div className={styles.waiting}>
          <DiceIcon />
          <p className={styles.waitingText}>{WAITING_TEXT[timeRule]}</p>
        </div>
      )}

      {me.host && (
        <HostNote>
          <p className={layout.hint}>
            {timeRule === 'stopped'
              ? '모두 한 번씩 뽑혔는데 아직 아무도 정하지 않았어요. 다른 사람 뽑기를 누르면 처음부터 다시 뽑아요.'
              : '뽑힌 사람이 자리에 없는 것 같으면 다른 사람을 뽑을 수 있어요.'}
          </p>
          {showPickTurn(room.pickTurn) && <p className={styles.turn}>지금 {room.pickTurn}번째 뽑기예요.</p>}
          {/* 방장은 메뉴를 정하지 않는다. 뽑힌 사람이 자리에 없을 때 다른 사람에게 넘기기만 한다. */}
          <Button variant="quiet" onClick={actions.nextPhase}>
            다른 사람 뽑기
          </Button>
        </HostNote>
      )}
    </section>
  )
}
