import { useBallotDraft } from '../hooks/useBallotDraft'
import type { MenuItem, Vote } from '../types/room'
import { MAX_VOTES } from '../utils/vote'
import layout from './phases/PhaseLayout.module.css'
import { Button } from './ui/Button'
import { MenuRow } from './ui/MenuRow'
import styles from './BallotForm.module.css'

type Props = {
  menus: MenuItem[]
  myMenuId: string | null
  onSubmit: (votes: Vote[]) => void
  onAllGood: () => void
}

/**
 * 투표지. 메뉴마다 +1 또는 -1을 고르고(모두 합쳐 2표까지) "제출"하거나, "다 좋음"을 누른다.
 * 둘 다 누르면 바로 처리되고 바꿀 수 없다. 확인창은 띄우지 않고, 바꿀 수 없다는 것을 버튼 위에 미리 적어 둔다.
 * 시안대로 남은 표를 동그라미로도 보여주고(쓴 표는 빈 동그라미), 고른 +1은 주황, -1은 파랑으로 칠한다.
 */
export function BallotForm({ menus, myMenuId, onSubmit, onAllGood }: Props) {
  const draft = useBallotDraft()

  return (
    <section className={styles.ballot} aria-label="투표지">
      <div className={layout.group}>
        <div className={styles.header}>
          <p className={styles.remaining}>
            남은 표 <strong>{draft.remaining}개</strong>
          </p>
          <span className={styles.tokens} aria-hidden="true">
            {Array.from({ length: MAX_VOTES }, (_, index) => (
              <span key={index} className={index < draft.remaining ? `${styles.token} ${styles.left}` : styles.token} />
            ))}
          </span>
        </div>
        <p className={layout.hint}>한 메뉴에 1표씩, +1은 먹고 싶다, -1은 먹기 싫다예요. 내 메뉴에도 줄 수 있어요.</p>
        <ul className={layout.rows}>
          {menus.map((menu) => {
            const chosen = draft.points[menu.id]
            const noVotesLeft = draft.remaining === 0 && chosen === undefined
            return (
              <MenuRow key={menu.id} name={menu.name} mine={menu.id === myMenuId}>
                <button
                  type="button"
                  className={`${styles.point} ${styles.plus}`}
                  aria-pressed={chosen === 1}
                  disabled={noVotesLeft}
                  onClick={() => draft.toggle(menu.id, 1)}
                >
                  +1
                </button>
                <button
                  type="button"
                  className={`${styles.point} ${styles.minus}`}
                  aria-pressed={chosen === -1}
                  disabled={noVotesLeft}
                  onClick={() => draft.toggle(menu.id, -1)}
                >
                  -1
                </button>
              </MenuRow>
            )
          })}
        </ul>
      </div>

      <div className={layout.group}>
        <p className={layout.hint}>제출하거나 &apos;다 좋음&apos;을 누르면 바꿀 수 없어요.</p>
        <Button variant="primary" onClick={() => onSubmit(draft.votes)} disabled={draft.votes.length === 0}>
          제출
        </Button>
      </div>
      <Button onClick={onAllGood}>다 좋음</Button>
    </section>
  )
}
