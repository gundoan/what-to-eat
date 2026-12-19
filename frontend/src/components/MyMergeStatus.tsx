import type { Me } from '../types/room'
import { mergeGuide, myMergeState } from '../utils/merge'

type Props = {
  me: Me
  onFinish: () => void
}

/** 메뉴 정리 단계에서 내 메뉴가 어떻게 됐는지와 "정리 끝냄" 버튼. */
export function MyMergeStatus({ me, onFinish }: Props) {
  if (myMergeState(me) !== 'deciding') {
    return <p>{mergeGuide(me)}</p>
  }
  return (
    <section>
      <p className="hint">더 옮길 생각이 없으면 눌러 주세요.</p>
      <button type="button" onClick={onFinish}>
        정리 끝냄
      </button>
    </section>
  )
}
