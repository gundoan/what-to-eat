import { useEffect, useRef, useState } from 'react'
import {
  allGood,
  decidePick,
  finishMerge,
  getResult,
  joinRoom,
  mergeInto,
  nextPhase,
  propose,
  submitVotes,
  subscribeRoom,
  voteAllGood,
} from '../api/rooms'
import { ApiError } from '../api/client'
import type { Me, ResultView, RoomState, RoomView, Vote } from '../types/room'
import { isOlderView } from '../utils/viewOrder'

export type RoomError = 'NOT_FOUND' | 'FULL' | 'UNKNOWN'

/** 서버가 보낸 방 상태에, 이 브라우저의 시계 기준으로 바꾼 "단계가 끝나는 시각"을 더한 것. */
export type RoomSnapshot = RoomState & {
  /** 단계가 끝나는 시각(이 브라우저의 Date.now() 기준, 밀리초). 시간 제한이 없으면 null */
  localDeadline: number | null
  /** 이 상태를 받은 시각(이 브라우저의 Date.now() 기준) */
  receivedAt: number
}

type RoomScreen =
  | { phase: 'loading' }
  | { phase: 'error'; error: RoomError }
  | { phase: 'ready'; room: RoomSnapshot; me: Me; connected: boolean }
  /** 참여하지 않은 사람이 메뉴가 정해진 방을 열었을 때. 결과만 본다 */
  | { phase: 'result'; result: ResultView }

export type RoomActions = {
  /** 방장의 "시작"(대기 중), "다음 단계로", "다른 사람 뽑기"(랜덤 선택) */
  nextPhase: () => void
  propose: (menuName: string) => void
  allGood: () => void
  /** "이 메뉴로 하기": 내 메뉴를 다른 메뉴에 넣는다. 상대에게 묻지 않고 바로 된다 */
  mergeInto: (targetMenuId: string) => void
  /** "정리 끝냄" */
  finishMerge: () => void
  /** 표(1~2개)를 낸다 */
  submitVotes: (votes: Vote[]) => void
  /** 투표의 "다 좋음" */
  voteAllGood: () => void
  /** 랜덤 선택에서 뽑힌 사람이 메뉴를 정한다 */
  decidePick: (menuName: string) => void
}

/**
 * 방 화면의 로직.
 * 1) 링크로 들어오면 참여한다(이미 참여한 브라우저면 같은 참여자로 돌아온다).
 *    메뉴가 정해진 방이라 참여할 수 없으면, 참여하는 대신 결과만 불러온다(결과 공유).
 * 2) SSE로 연결해서 방 상태나 내 정보가 바뀔 때마다 화면을 갱신한다.
 * 3) 시작, 제안, "다 좋음", "이 메뉴로 하기" 같은 행동을 서버에 보낸다.
 */
export function useRoom(code: string) {
  const [screen, setScreen] = useState<RoomScreen>({ phase: 'loading' })
  const [actionError, setActionError] = useState<string | null>(null)
  // 답이 오기 전에 같은 버튼을 또 누르면(빨리 두 번 누르기) 두 번째는 보내지 않는다. 확인창이 없어서 두 번 누르기 쉽고,
  // 그러면 두 번째 요청이 "이미 투표했습니다" 같은 이유로 거절되어 오류처럼 보인다.
  // 다른 버튼은 막지 않는다. 방장이 "정리 끝냄"을 누르고 바로 "다음 단계로"를 누르는 것처럼, 이어서 누르는 것은 정상이다.
  const sending = useRef(new Set<keyof RoomActions>())

  useEffect(() => {
    let closed = false
    let unsubscribe: (() => void) | null = null

    joinRoom(code)
      .then((view) => {
        if (closed) return
        setScreen(withView(view))
        unsubscribe = subscribeRoom(code, {
          // SSE에는 방 상태와 내 정보가 함께 온다. 다른 사람의 행동으로 내 정보가 바뀌어도(내 메뉴가 합쳐짐 등) 바로 보인다.
          // 다시 연결될 때도 서버가 지금 화면 정보를 먼저 보내주므로, 따로 다시 불러올 필요가 없다.
          onView: (latest) => setScreen(withView(latest)),
          onConnectionChange: (connected) =>
            setScreen((current) => (current.phase === 'ready' ? { ...current, connected } : current)),
        })
      })
      .catch((e: unknown) => {
        if (closed) return
        if (e instanceof ApiError && e.code === 'VOTING_ENDED') {
          // 메뉴가 정해진 방에는 새로 참여할 수 없다. 대신 결과는 참여하지 않아도 볼 수 있다.
          getResult(code)
            .then((result) => {
              if (!closed) setScreen({ phase: 'result', result })
            })
            .catch(() => {
              if (!closed) setScreen({ phase: 'error', error: 'UNKNOWN' })
            })
          return
        }
        setScreen({ phase: 'error', error: toRoomError(e) })
      })

    return () => {
      closed = true
      unsubscribe?.()
    }
  }, [code])

  /** 행동 하나를 서버에 보낸다. 같은 행동(name)의 답을 기다리는 중이면 보내지 않는다. */
  async function run(name: keyof RoomActions, action: () => Promise<RoomView>) {
    if (sending.current.has(name)) return
    sending.current.add(name)
    setActionError(null)
    try {
      setScreen(withView(await action()))
    } catch (e) {
      setActionError(e instanceof ApiError ? e.message : '요청을 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.')
    } finally {
      sending.current.delete(name)
    }
  }

  const actions: RoomActions = {
    nextPhase: () => {
      if (screen.phase === 'ready') {
        void run('nextPhase', () => nextPhase(code, screen.room.status, screen.room.pickTurn))
      }
    },
    propose: (menuName) => void run('propose', () => propose(code, menuName)),
    allGood: () => void run('allGood', () => allGood(code)),
    mergeInto: (targetMenuId) => void run('mergeInto', () => mergeInto(code, targetMenuId)),
    finishMerge: () => void run('finishMerge', () => finishMerge(code)),
    submitVotes: (votes) => void run('submitVotes', () => submitVotes(code, votes)),
    voteAllGood: () => void run('voteAllGood', () => voteAllGood(code)),
    decidePick: (menuName) => void run('decidePick', () => decidePick(code, menuName)),
  }

  return { screen, actions, actionError }
}

/**
 * 서버 시각과 이 브라우저 시각의 차이를 이용해, 끝나는 시각을 이 브라우저 시계 기준으로 바꾼다.
 * 그래서 휴대폰 시계가 틀려도 남은 시간은 맞게 보인다. 렌더링 중이 아니라 상태를 받는 순간에만 부른다.
 */
function toSnapshot(state: RoomState): RoomSnapshot {
  const now = Date.now()
  const offset = Date.parse(state.serverTime) - now
  const localDeadline = state.phaseEndsAt === null ? null : Date.parse(state.phaseEndsAt) - offset
  return { ...state, localDeadline, receivedAt: now }
}

function toRoomError(e: unknown): RoomError {
  if (e instanceof ApiError && e.code === 'ROOM_NOT_FOUND') return 'NOT_FOUND'
  if (e instanceof ApiError && e.code === 'ROOM_FULL') return 'FULL'
  return 'UNKNOWN'
}

/**
 * 서버가 보낸 화면 정보(RoomView)를 반영하는 상태 변경 함수를 만든다.
 * HTTP 응답과 SSE 이벤트는 도착 순서가 바뀔 수 있어서, 지금 가진 것보다 옛 정보는 버린다(isOlderView).
 * 방 상태와 내 정보는 같은 순간에 만들어진 것이라 함께 반영한다.
 */
function withView(view: RoomView): (current: RoomScreen) => RoomScreen {
  return (current) => {
    if (current.phase !== 'ready') {
      return { phase: 'ready', room: toSnapshot(view.room), me: view.me, connected: true }
    }
    if (isOlderView(view.room, current.room)) {
      return current
    }
    return { ...current, room: toSnapshot(view.room), me: view.me }
  }
}
