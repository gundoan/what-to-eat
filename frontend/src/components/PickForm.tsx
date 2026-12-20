import { useId, useState } from 'react'
import type { MenuItem } from '../types/room'
import type { PickTimeRule } from '../utils/pick'
import layout from './phases/PhaseLayout.module.css'
import styles from './PickForm.module.css'
import { Button } from './ui/Button'
import { DiceIcon } from './ui/Icons'
import { TextInput } from './ui/TextInput'

/**
 * 뽑힌 사람에게 보이는 안내. 제한 없음이면 남은 시간 자리에 "시간 제한 없음"이 이미 보이므로, 이 줄은 재미있게 쓴다.
 * 카드 제목("내가 뽑혔어요!")처럼 뽑힌 사람이 속으로 하는 말투다.
 */
const TIME_HINT: Record<PickTimeRule, string> = {
  limited: '시간 안에 정하지 않으면 다른 사람이 뽑혀요.',
  stopped: '모두 한 번씩 뽑혀서 이제 시간 제한이 없어요. 진짜 내가 좋아하는 걸로 가자!',
  noLimit: '진짜 내가 좋아하는 걸로 가자!',
}

type Props = {
  /** 남아 있는 메뉴. 고르면 입력칸에 들어가게 보여준다. 아무도 메뉴를 내지 않았으면 비어 있다 */
  menus: MenuItem[]
  timeRule: PickTimeRule
  onDecide: (menuName: string) => void
}

/**
 * 랜덤으로 뽑힌 사람이 메뉴를 정하는 카드. 나온 메뉴를 누르면 입력칸에 이름이 들어가고, 아무 이름이나 직접 써도 된다(1~30자).
 * "이 메뉴로 정하기"를 눌러야 정해진다. 정하는 순간 모두에게 결정으로 공개되고 바꿀 수 없는데,
 * 메뉴마다 버튼이 줄지어 있어서 한 번에 정해지면 옆 메뉴를 잘못 눌렀을 때 되돌릴 수 없다. 그래서 고르기와 정하기를 나눴다.
 */
export function PickForm({ menus, timeRule, onDecide }: Props) {
  const [menuName, setMenuName] = useState('')
  const chosen = menuName.trim()
  const titleId = useId()

  return (
    <section className={styles.card} aria-labelledby={titleId}>
      <div className={styles.head}>
        <h2 id={titleId} className={styles.title}>
          <DiceIcon />
          내가 뽑혔어요!
        </h2>
        <p className={styles.lead}>먹을 메뉴를 정해 주세요.</p>
        <p className={layout.hint}>{TIME_HINT[timeRule]}</p>
      </div>

      {menus.length > 0 && (
        <div className={layout.group}>
          <h3 className={layout.heading}>나온 메뉴에서 고르기</h3>
          <p className={layout.hint}>고르면 아래 칸에 들어가요. &apos;이 메뉴로 정하기&apos;를 눌러야 정해져요.</p>
          <ul className={styles.chips}>
            {menus.map((menu) => (
              <li key={menu.id} className={styles.chipItem}>
                <button
                  type="button"
                  className={styles.chip}
                  aria-pressed={chosen === menu.name}
                  onClick={() => setMenuName(menu.name)}
                >
                  {menu.name}
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}

      <form
        className={styles.form}
        onSubmit={(event) => {
          event.preventDefault()
          if (chosen !== '') onDecide(chosen)
        }}
      >
        <TextInput
          aria-label="정할 메뉴 이름"
          value={menuName}
          onChange={(event) => setMenuName(event.target.value)}
          maxLength={30}
          placeholder={menus.length > 0 ? '고르거나 직접 쓰기 (예: 포테이토 피자)' : '메뉴 이름 (예: 포테이토 피자)'}
        />
        <Button type="submit" variant="primary" disabled={chosen === ''}>
          이 메뉴로 정하기
        </Button>
      </form>
    </section>
  )
}
