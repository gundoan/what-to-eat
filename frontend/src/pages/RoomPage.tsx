import { Link, useParams } from 'react-router'
import { CopyLinkButton } from '../components/CopyLinkButton'
import { AppHeader } from '../components/layout/AppHeader'
import { HostNote } from '../components/layout/HostNote'
import { ParticipantCount } from '../components/layout/ParticipantCount'
import { PhaseTrail } from '../components/layout/PhaseTrail'
import { FinishedPhase } from '../components/phases/FinishedPhase'
import { MergingPhase } from '../components/phases/MergingPhase'
import { ProposingPhase } from '../components/phases/ProposingPhase'
import { RandomPickPhase } from '../components/phases/RandomPickPhase'
import { VotingPhase } from '../components/phases/VotingPhase'
import { WaitingPhase } from '../components/phases/WaitingPhase'
import { ResultBanner } from '../components/ResultBanner'
import { ResultSummary } from '../components/ResultSummary'
import { Scene } from '../components/scene/Scene'
import { ShareResultButton } from '../components/ShareResultButton'
import { useCrowdSeed } from '../hooks/useCrowdSeed'
import { useRoom, type RoomError } from '../hooks/useRoom'
import type { RoomStatus } from '../types/room'
import styles from './RoomPage.module.css'

const STATUS_LABELS: Record<RoomStatus, string> = {
  WAITING: '대기 중',
  PROPOSING: '메뉴 제안 중',
  MERGING: '메뉴 정리 중',
  VOTING: '투표 중',
  REVOTING: '재투표 중',
  RANDOM_PICK: '랜덤 선택',
  FINISHED: '종료',
}

const ERROR_MESSAGES: Record<RoomError, string> = {
  NOT_FOUND: '방을 찾을 수 없어요. 링크를 다시 확인해 주세요.',
  FULL: '방 정원(50명)이 가득 찼어요.',
  UNKNOWN: '방에 들어가지 못했어요. 잠시 뒤 다시 시도해 주세요.',
}

/**
 * 방장 카드(방장 안내 + "다음 단계로")를 단계 화면이 아래쪽에 직접 그리는 단계.
 * 나머지 단계(대기, 랜덤 선택, 종료)에서는 지금처럼 방장 안내를 위쪽에 둔다. 랜덤 선택과 종료는 디자인 4단계에서 옮긴다.
 */
const HOST_CARD_STATUSES: ReadonlySet<RoomStatus> = new Set(['PROPOSING', 'MERGING', 'VOTING', 'REVOTING'])

/** 풍경을 낮은 띠로 줄여서 보여주는 단계. 할 일이 많은 단계라 화면을 덜 차지하게 한다 */
const BAND_STATUSES: ReadonlySet<RoomStatus> = new Set(['PROPOSING', 'MERGING', 'VOTING', 'REVOTING', 'RANDOM_PICK'])

export function RoomPage() {
  const { code = '' } = useParams()
  const { screen, actions, actionError } = useRoom(code)
  const crowdSeed = useCrowdSeed(code)

  if (screen.phase === 'loading') {
    return (
      <main>
        <AppHeader />
        <div className={styles.body}>
          <p className={styles.notice}>방에 들어가는 중...</p>
        </div>
      </main>
    )
  }

  if (screen.phase === 'error') {
    return (
      <main>
        <AppHeader />
        <div className={styles.body}>
          <p role="alert" className={styles.alert}>
            {ERROR_MESSAGES[screen.error]}
          </p>
          <Link to="/">새 방 만들기</Link>
        </div>
      </main>
    )
  }

  if (screen.phase === 'result') {
    // 참여하지 않은 사람이 메뉴가 정해진 방을 열었다. 참여 인원이나 내 표 없이 결과만 보여준다.
    // 참여하지 않았으니 진행 단계도 보여주지 않는다. 캐릭터 수는 참여 인원이라, 풍경에도 캐릭터를 세우지 않는다.
    const { result, voteScores, revoteScores } = screen.result
    return (
      <main>
        <AppHeader status={STATUS_LABELS.FINISHED} />
        <div className={styles.outsiderScene}>
          <Scene size="result" count={0} seed={crowdSeed} banner={<ResultBanner name={result.name} />} />
        </div>
        <div className={styles.body}>
          <div>
            <p className={styles.lead}>이 방은 메뉴가 정해졌어요</p>
            <p className={styles.sub}>메뉴가 정해진 뒤에는 새로 참여할 수 없어요. 결과만 볼 수 있어요.</p>
          </div>
          <ResultSummary result={result} voteScores={voteScores} revoteScores={revoteScores} />
          <ShareResultButton menuName={result.name} />
          <p>
            <Link to="/">새 방 만들기</Link>
          </p>
        </div>
      </main>
    )
  }

  const { room, me, connected } = screen
  const band = BAND_STATUSES.has(room.status)
  const participants = (
    <ParticipantCount participantCount={room.participantCount} connectedCount={room.connectedCount} compact={band} />
  )
  return (
    <main>
      <AppHeader status={STATUS_LABELS[room.status]} />
      <PhaseTrail status={room.status} />
      {/* 대기 중에는 큰 풍경에 캐릭터가 모이고, 단계가 시작되면 낮은 띠로 줄인다. 끝나면 다시 큰 풍경에서 그릇이 열린다 */}
      {room.status === 'WAITING' && <Scene size="large" count={room.participantCount} seed={crowdSeed} />}
      {band && (
        <Scene
          size="band"
          count={room.participantCount}
          seed={crowdSeed}
          ballotBox={room.status === 'VOTING' || room.status === 'REVOTING'}
        >
          {participants}
        </Scene>
      )}
      {room.status === 'FINISHED' && room.result && (
        <Scene
          size="result"
          count={room.participantCount}
          seed={crowdSeed}
          banner={<ResultBanner name={room.result.name} />}
        />
      )}
      <div className={styles.body}>
        {!band && participants}
        {me.host && !HOST_CARD_STATUSES.has(room.status) && <HostNote />}
        {!connected && (
          <p role="status" className={styles.notice}>
            연결이 끊겨서 다시 연결하는 중이에요...
          </p>
        )}
        {actionError && (
          <p role="alert" className={styles.alert}>
            {actionError}
          </p>
        )}

        {room.status === 'WAITING' && (
          <WaitingPhase me={me} phaseDurations={room.phaseDurations} onStart={actions.nextPhase} />
        )}
        {room.status === 'PROPOSING' && <ProposingPhase room={room} me={me} actions={actions} />}
        {room.status === 'MERGING' && <MergingPhase room={room} me={me} actions={actions} />}
        {(room.status === 'VOTING' || room.status === 'REVOTING') && (
          // key를 단계로 줘서, 재투표가 시작되면 고르던 표를 버리고 새 투표지로 시작한다.
          <VotingPhase key={room.status} room={room} me={me} actions={actions} />
        )}
        {room.status === 'RANDOM_PICK' && <RandomPickPhase room={room} me={me} actions={actions} />}
        {room.status === 'FINISHED' && <FinishedPhase room={room} me={me} />}

        {/* 메뉴가 정해지면 새로 참여할 수 없으니, 참여 링크 대신 결과를 보낸다. 결과는 끝난 방에만 있다.
            대기 중에는 대기 화면이 큰 버튼으로 보여주고, 단계가 시작된 뒤에는 링크를 보낼 일이 줄어서 작은 글자 버튼으로 둔다. */}
        {room.status !== 'WAITING' && room.status !== 'FINISHED' && <CopyLinkButton variant="text" />}
        {room.result && <ShareResultButton menuName={room.result.name} />}
      </div>
    </main>
  )
}
