import { DurationSelect } from '../components/DurationSelect'
import { AppHeader } from '../components/layout/AppHeader'
import { Button } from '../components/ui/Button'
import { useCreateRoom } from '../hooks/useCreateRoom'
import styles from './HomePage.module.css'

export function HomePage() {
  const { durations, setDuration, submit, submitting, error, canSubmit } = useCreateRoom()

  return (
    <main>
      <AppHeader />
      <p className={styles.intro}>익명으로 메뉴를 제안하고 투표해서 정해요.</p>

      <form
        className={styles.form}
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <section className={styles.times}>
          <h2 className={styles.heading}>단계별 시간</h2>
          <DurationSelect
            label="제안"
            value={durations.proposalSeconds}
            onChange={(seconds) => setDuration('proposalSeconds', seconds)}
          />
          <DurationSelect
            label="메뉴 정리"
            value={durations.mergeSeconds}
            onChange={(seconds) => setDuration('mergeSeconds', seconds)}
          />
          <DurationSelect
            label="투표 (재투표도 같은 시간)"
            value={durations.voteSeconds}
            onChange={(seconds) => setDuration('voteSeconds', seconds)}
          />
          <DurationSelect
            label="랜덤 선택"
            value={durations.randomPickSeconds}
            onChange={(seconds) => setDuration('randomPickSeconds', seconds)}
          />
        </section>

        {error && (
          <p role="alert" className={styles.alert}>
            {error}
          </p>
        )}
        <Button type="submit" variant="primary" disabled={submitting || !canSubmit}>
          {submitting ? '만드는 중...' : '방 만들기'}
        </Button>
      </form>
    </main>
  )
}
