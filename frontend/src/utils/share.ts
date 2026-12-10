/** "결과 공유"가 어떻게 끝났는지. 화면은 copied일 때만 "복사했어요"를 보여준다. */
export type ShareOutcome = 'shared' | 'copied' | 'prompted' | 'cancelled'

/** "결과 공유"로 보내는 말. 방 링크는 따로 붙는다. */
export function resultMessage(menuName: string): string {
  return `메뉴가 정해졌어요: ${menuName}`
}

/**
 * 결정된 메뉴와 방 링크를 보낸다(결과 공유).
 * 1) 공유 창(Web Share API)이 있으면 띄운다. 휴대폰에서는 카톡, 문자 등으로 바로 보낼 수 있다.
 * 2) 공유 창이 없거나 열지 못하면 보낼 내용을 복사한다.
 * 3) 복사도 안 되면(HTTPS가 아닌 주소 등) 보낼 내용이 담긴 창을 띄워서 직접 복사하게 한다.
 *
 * 버튼을 누른 그 순간에 불러야 한다. 브라우저는 사용자가 막 누른 경우에만 공유 창을 열어 준다.
 */
export async function shareResult(menuName: string, url: string): Promise<ShareOutcome> {
  const text = resultMessage(menuName)
  if (typeof navigator.share === 'function') {
    try {
      await navigator.share({ title: '뭐먹지?', text, url })
      return 'shared'
    } catch (e) {
      // 공유 창을 그냥 닫으면 AbortError다. 사용자가 그만둔 것이니 복사로 넘어가지 않는다.
      if (e instanceof DOMException && e.name === 'AbortError') return 'cancelled'
      // 그 밖의 실패(공유 창을 열 수 없음 등)는 복사로 넘어간다.
    }
  }

  const message = `${text}\n${url}`
  try {
    // HTTPS가 아닌 주소에서는 navigator.clipboard가 없어서 여기서 오류가 난다.
    await navigator.clipboard.writeText(message)
    return 'copied'
  } catch {
    window.prompt('아래 내용을 복사해서 보내주세요.', message)
    return 'prompted'
  }
}
