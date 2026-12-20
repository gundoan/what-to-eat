import { useState } from 'react'
import type { Me } from '../types/room'
import layout from './phases/PhaseLayout.module.css'
import { Button } from './ui/Button'
import { TextInput } from './ui/TextInput'
import styles from './ProposalForm.module.css'

type Props = {
  me: Me
  onPropose: (menuName: string) => void
  onAllGood: () => void
}

/**
 * 내 메뉴 제안·바꾸기와 "다 좋음". 단계가 끝나기 전에는 몇 번이든 바꿀 수 있다.
 * 아직 내지 않았으면 "제안하기"가 이 화면의 주요 버튼(주황)이다. 낸 뒤에는 더 할 일이 없으니 "바꾸기"를 흰 버튼으로 낮춘다.
 */
export function ProposalForm({ me, onPropose, onAllGood }: Props) {
  const [menuName, setMenuName] = useState('')

  return (
    <section className={styles.proposal} aria-label="내 제안">
      {me.proposal && (
        <p className={styles.current}>
          내 제안: <strong>{me.proposal}</strong>
        </p>
      )}
      {me.allGood && <p className={layout.notice}>다 좋음을 눌렀어요. 마음이 바뀌면 지금 제안해도 돼요.</p>}

      <form
        className={styles.form}
        onSubmit={(event) => {
          event.preventDefault()
          if (menuName.trim() === '') return
          onPropose(menuName)
          setMenuName('')
        }}
      >
        <TextInput
          aria-label="메뉴 이름"
          value={menuName}
          onChange={(event) => setMenuName(event.target.value)}
          maxLength={30}
          placeholder="음식 이름 (예: 포테이토 피자)"
        />
        <Button type="submit" variant={me.proposal ? 'secondary' : 'primary'}>
          {me.proposal ? '바꾸기' : '제안하기'}
        </Button>
      </form>

      {!me.allGood && <Button onClick={onAllGood}>{me.proposal ? '제안 취소하고 다 좋음' : '다 좋음'}</Button>}
    </section>
  )
}
