import { useState } from 'react'

/** 참여 링크 복사. 복사할 수 없는 환경(HTTPS가 아닌 주소 등)이면 링크를 담은 창을 띄운다. */
export function CopyLinkButton() {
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
    <button type="button" onClick={() => void copy()}>
      {copied ? '링크를 복사했어요' : '참여 링크 복사'}
    </button>
  )
}
