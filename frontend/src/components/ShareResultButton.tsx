import { useState } from 'react'
import { shareResult } from '../utils/share'

type Props = {
  /** 결정된 메뉴 이름 */
  menuName: string
}

/**
 * "결과 공유" 버튼. 결과를 보는 사람이면 참여하지 않았어도 누구나 누를 수 있다.
 * 보내는 내용은 "메뉴가 정해졌어요: (메뉴)"와 방 링크다. 복사로 보냈을 때만 "복사했어요"로 바뀐다.
 */
export function ShareResultButton({ menuName }: Props) {
  const [copied, setCopied] = useState(false)

  async function share() {
    const outcome = await shareResult(menuName, window.location.href)
    setCopied(outcome === 'copied')
  }

  return (
    <button type="button" onClick={() => void share()}>
      {copied ? '결과를 복사했어요' : '결과 공유'}
    </button>
  )
}
