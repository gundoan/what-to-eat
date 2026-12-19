// 서버 API가 주고받는 데이터 모양. 백엔드의 RoomState, RoomView와 같아야 한다.

export type RoomStatus = 'WAITING' | 'PROPOSING' | 'MERGING' | 'VOTING' | 'REVOTING' | 'RANDOM_PICK' | 'FINISHED'

export type PhaseDurations = {
  proposalSeconds: number
  mergeSeconds: number
  voteSeconds: number
  randomPickSeconds: number
}

export type MenuItem = {
  /** 공개 번호(무작위). 올라온 순서와 상관없다 */
  id: string
  name: string
}

/** AUTO: 이름이 같아서 정리함, DIRECT: 누군가 "이 메뉴로 하기"를 함 */
export type MergeGroupKind = 'AUTO' | 'DIRECT'

/** 메뉴 정리 기록 하나: 메뉴 몇 개가 하나로 정리됐다. 누가 정리했는지는 없다. */
export type MergeGroup = {
  id: string
  kind: MergeGroupKind
  /** 정리된 메뉴(사라진 메뉴 포함), 가나다순 */
  menus: MenuItem[]
  /** 정리되고 남은 메뉴. DIRECT면 "이 메뉴로 하기"로 고른 메뉴이고, 나머지가 옮긴 메뉴다 */
  representative: MenuItem
}

/** 표 하나의 점수. +1(먹고 싶다) 또는 -1(먹기 싫다) */
export type VotePoint = 1 | -1

export type Vote = {
  menuId: string
  point: VotePoint
}

/** 한 메뉴가 받은 점수. 누가 어떻게 찍었는지는 없다. */
export type MenuScore = {
  menu: MenuItem
  plus: number
  minus: number
  total: number
}

/** 내가 낸 투표지. "다 좋음"이면 votes가 비어 있다. */
export type Ballot = {
  allGood: boolean
  votes: Vote[]
}

/**
 * 메뉴가 어떻게 결정됐는지.
 * ONLY_MENU: 메뉴가 하나뿐이라 투표 없이, VOTE: 투표로, REVOTE: 재투표로,
 * REVOTE_RANDOM: 재투표도 동점이거나 아무도 안 찍어서 서버가 무작위로, PICKED: 랜덤으로 뽑힌 사람이 정함
 */
export type ResultReason = 'ONLY_MENU' | 'VOTE' | 'REVOTE' | 'REVOTE_RANDOM' | 'PICKED'

export type RoomResult = {
  /** 결정된 메뉴 이름. 뽑힌 사람이 정한 이름이면 메뉴 목록에 없을 수 있다 */
  name: string
  reason: ResultReason
}

/** 방 참여자 모두에게 똑같이 보이는 방 상태. */
export type RoomState = {
  code: string
  /**
   * 방 상태가 바뀔 때마다 서버가 올리는 번호. HTTP 응답과 SSE는 도착 순서가 바뀔 수 있어서,
   * 이미 가진 것보다 번호가 낮은 상태는 늦게 도착한 옛 상태로 보고 버린다(utils/viewOrder.ts)
   */
  version: number
  status: RoomStatus
  phaseDurations: PhaseDurations
  /** 참여 인원: 방에 들어온 적 있는 사람 수. 나가도 줄지 않는다(정원과 "N명 중 M명 끝냄"에 쓴다) */
  participantCount: number
  /** 지금 접속 중인 사람 수: 방 화면을 열어 둔 사람 수. 탭을 여러 개 연 사람도 한 명이다. 보여주기만 한다 */
  connectedCount: number
  /** 지금 단계가 끝나는 시각(ISO 문자열). 시간 제한이 없는 단계면 null. 랜덤 선택에서 모두 한 번씩 뽑혀 자동 다시 뽑기가 멈췄을 때도 null */
  phaseEndsAt: string | null
  /** 이 상태를 만든 순간의 서버 시각(ISO 문자열) */
  serverTime: string
  /** 남아 있는 메뉴(다른 메뉴에 합쳐진 것은 빠진다), 가나다순. 누가 냈는지는 없다 */
  menus: MenuItem[]
  /** 지금 단계(제안, 메뉴 정리, 투표, 재투표)를 끝낸 사람 수 */
  doneCount: number
  /** 메뉴 정리 기록들(제안이 끝날 때부터 생긴다) */
  mergeGroups: MergeGroup[]
  /** 지금 표를 줄 수 있는 메뉴. 투표면 남은 메뉴 전부, 재투표면 동점이었던 메뉴. 투표 중이 아니면 비어 있다 */
  voteCandidates: MenuItem[]
  /** 첫 투표의 메뉴별 점수(총점이 높은 순). 투표가 끝난 뒤에만 온다 */
  voteScores: MenuScore[]
  /** 재투표의 메뉴별 점수. 재투표가 끝난 뒤에만 온다 */
  revoteScores: MenuScore[]
  /** 랜덤 선택에서 지금 몇 번째 뽑기인지. 누가 뽑혔는지는 없다. 랜덤 선택이 아니면 null */
  pickTurn: number | null
  /** 결정된 메뉴와 결정 이유. 끝나기 전에는 null */
  result: RoomResult | null
}

/** 받는 사람 본인에 대한 정보. 다른 사람이 방장인지, 무엇을 냈는지는 알 수 없다. */
export type Me = {
  host: boolean
  /** 내가 제안한 메뉴 이름(합쳐졌어도 원래 이름) */
  proposal: string | null
  allGood: boolean
  /** 남아 있는 내 메뉴의 공개 번호. 메뉴가 없거나 다른 메뉴에 합쳐졌으면 null */
  menuId: string | null
  /** 내 메뉴가 최종적으로 들어간 메뉴 이름 */
  mergedInto: string | null
  /** 메뉴 정리 단계에서 다른 메뉴가 내 메뉴로 들어와 있는지. 그러면 내 메뉴는 다른 메뉴로 옮길 수 없다 */
  menuJoined: boolean
  /** 지금 내가 "이 메뉴로 하기"를 할 수 있는 메뉴들의 번호 */
  mergeTargetIds: string[]
  /** 내가 이번 판(투표 또는 재투표)에 낸 투표지. 아직 내지 않았으면 null */
  ballot: Ballot | null
  /** 랜덤 선택에서 내가 뽑혀서 메뉴를 정해야 하는지. 본인에게만 온다 */
  picking: boolean
  /** 지금 단계(제안, 메뉴 정리, 투표, 재투표)에서 할 일을 끝냈는지 */
  done: boolean
}

/** 한 참여자가 받는 화면 정보. HTTP 응답과 SSE 이벤트 모두 이 모양이다. */
export type RoomView = {
  room: RoomState
  me: Me
}

/** 메뉴가 정해진 방의 결과. 참여하지 않은 사람도 링크로 본다(결과 공유). 백엔드의 ResultView와 같아야 한다. */
export type ResultView = {
  result: RoomResult
  /** 첫 투표의 메뉴별 점수(총점이 높은 순). 투표 없이 정해졌으면 비어 있다 */
  voteScores: MenuScore[]
  /** 재투표의 메뉴별 점수. 재투표를 하지 않았거나, 재투표에서 아무도 표를 내지 않았으면 비어 있다 */
  revoteScores: MenuScore[]
}
