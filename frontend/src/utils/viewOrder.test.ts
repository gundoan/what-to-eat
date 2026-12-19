import { describe, expect, it } from 'vitest'
import { isOlderView } from './viewOrder'

const at = (version: number, serverTime: string) => ({ version, serverTime })

describe('isOlderView', () => {
  it('번호가 낮으면 서버 시각이 더 늦어도 옛것이다', () => {
    // 내 요청의 응답(번호 8)을 받은 뒤, 그 전 변경을 커밋 직후에 읽은 SSE(번호 7)가 늦게 도착했다
    const response = at(8, '2026-12-19T10:00:00.100Z')
    const lateEvent = at(7, '2026-12-19T10:00:00.105Z')
    expect(isOlderView(lateEvent, response)).toBe(true)
  })

  it('번호가 높으면 서버 시각이 더 이르더라도 새것이다', () => {
    const event = at(7, '2026-12-19T10:00:00.105Z')
    const response = at(8, '2026-12-19T10:00:00.100Z')
    expect(isOlderView(response, event)).toBe(false)
  })

  it('번호가 같으면 서버 시각이 이른 쪽이 옛것이다', () => {
    // 방 상태는 같고 "지금 접속 중" 인원만 바뀐 경우
    const earlier = at(8, '2026-12-19T10:00:00.000Z')
    const later = at(8, '2026-12-19T10:00:01.000Z')
    expect(isOlderView(earlier, later)).toBe(true)
    expect(isOlderView(later, earlier)).toBe(false)
  })

  it('번호와 서버 시각이 모두 같으면 옛것이 아니다(그대로 반영해도 같다)', () => {
    const view = at(8, '2026-12-19T10:00:00.000Z')
    expect(isOlderView(view, { ...view })).toBe(false)
  })
})
