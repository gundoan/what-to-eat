import type { RoomState } from '../types/room'

type Ordered = Pick<RoomState, 'version' | 'serverTime'>

/**
 * 새로 받은 방 상태가 지금 화면에 있는 것보다 옛것인지.
 *
 * 화면은 내 요청의 HTTP 응답과 SSE로 방 상태를 받는데, 둘은 도착 순서가 바뀔 수 있다.
 * 예를 들어 내가 투표를 내서 "투표함" 응답을 받은 뒤에, 그 전의 다른 변경을 알리는 SSE가 늦게 도착할 수 있다.
 * 그 SSE를 그대로 그리면 화면이 잠깐 내가 투표하기 전으로 돌아간다.
 *
 * - 서버는 방 상태가 바뀔 때마다 번호(version)를 올리므로, 번호가 낮으면 옛것이다.
 *   서버 시각으로는 가릴 수 없다. 응답은 커밋 전에 만들고 SSE는 커밋된 것을 읽어서, 시각이 늦어도 옛 상태일 수 있다.
 * - 번호가 같으면 방 상태는 같고 "지금 접속 중" 인원만 다를 수 있다. 그때는 서버 시각이 늦은 쪽을 최신으로 본다.
 */
export function isOlderView(incoming: Ordered, current: Ordered): boolean {
  if (incoming.version !== current.version) {
    return incoming.version < current.version
  }
  return Date.parse(incoming.serverTime) < Date.parse(current.serverTime)
}
