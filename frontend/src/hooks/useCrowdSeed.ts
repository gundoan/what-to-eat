import { useState } from 'react'
import { crowdSeed, type SeedStorage } from '../utils/crowd'

/** 이 브라우저 탭의 저장소(sessionStorage). 저장소를 막아 둔 브라우저에서는 꺼내기만 해도 오류가 나서 감싼다 */
function tabStorage(): SeedStorage | undefined {
  try {
    return window.sessionStorage
  } catch {
    return undefined
  }
}

/** 이 방의 캐릭터 모양과 색을 정할 씨앗. 화면을 열 때 한 번 정하고, 새로고침해도 같은 값을 쓴다 */
export function useCrowdSeed(roomCode: string): number {
  const [seed] = useState(() => crowdSeed(roomCode, tabStorage()))
  return seed
}
