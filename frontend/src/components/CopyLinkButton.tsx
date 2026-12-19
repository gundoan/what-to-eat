import { useState } from 'react'
import { Button } from './ui/Button'

type Props = {
  /** 대기 중에는 사람을 모으는 것이 할 일이라 큰 버튼(secondary), 단계가 시작된 뒤에는 글자 버튼(text) */
  variant: 'secondary' | 'text'
}

/** 참여 링크 복사. 복사할 수 없는 환경(HTTPS가 아닌 주소 등)이면 링크를 담은 창을 띄운다. */
export function CopyLinkButton({ variant }: Props) {
  const [copied, setCopied] = useState(false)

  async function copy() {
    try {
      await navigator.clipboard.writeText(window.location.href)
      setCopied(true)
    } catch {
      window.prompt('아래 링크를 복사해서 보내주세요.', window.location.href)
    }
  }

  return (
    <Button variant={variant} onClick={() => void copy()}>
      {variant === 'text' && <LinkIcon />}
      {copied ? '링크를 복사했어요' : '참여 링크 복사'}
    </Button>
  )
}

/** 사슬 고리 모양. 글자 버튼에서만 앞에 붙인다 */
function LinkIcon() {
  return (
    <svg viewBox="0 0 18 18" width="18" height="18" aria-hidden="true">
      <path
        d="M7.5 10.5 L10.5 7.5 M8 5 L9.5 3.5 C11 2 13.5 2 15 3.5 C16.5 5 16.5 7.5 15 9 L13.5 10.5 M10 13 L8.5 14.5 C7 16 4.5 16 3 14.5 C1.5 13 1.5 10.5 3 9 L4.5 7.5"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.6"
        strokeLinecap="round"
      />
    </svg>
  )
}
