import { useState } from 'react'
import { shareResult } from '../utils/share'
import { Button } from './ui/Button'

type Props = {
  /** 결정된 메뉴 이름 */
  menuName: string
}

/**
 * "결과 공유" 버튼. 결과를 보는 사람이면 참여하지 않았어도 누구나 누를 수 있다. 결과 화면의 주요 버튼이다.
 * 보내는 내용은 "메뉴가 정해졌어요: (메뉴)"와 방 링크다. 복사로 보냈을 때만 "복사했어요"로 바뀐다.
 */
export function ShareResultButton({ menuName }: Props) {
  const [copied, setCopied] = useState(false)

  async function share() {
    const outcome = await shareResult(menuName, window.location.href)
    setCopied(outcome === 'copied')
  }

  return (
    <Button variant="primary" onClick={() => void share()}>
      <ShareIcon />
      {copied ? '결과를 복사했어요' : '결과 공유'}
    </Button>
  )
}

/** 상자에서 위로 나가는 화살표(보내기) */
function ShareIcon() {
  return (
    <svg viewBox="0 0 20 20" width="20" height="20" aria-hidden="true">
      <path
        d="M10 13 V3 M6 6.5 L10 2.5 L14 6.5 M5 10 H4 V17 H16 V10 H15"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}
