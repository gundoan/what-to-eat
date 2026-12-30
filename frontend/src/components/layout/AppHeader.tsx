import { Link } from 'react-router'
import styles from './AppHeader.module.css'

type Props = {
  /** 지금 방 상태(예: "투표 중"). 방 만들기 화면처럼 방이 없으면 비운다 */
  status?: string
}

/** 화면 맨 위 머리글: 그릇 아이콘, 서비스 이름, 지금 방 상태. 아이콘이나 이름을 누르면 첫 화면(방 만들기)으로 간다 */
export function AppHeader({ status }: Props) {
  return (
    <header className={styles.header}>
      {/*
        아이콘과 이름을 한 링크로 묶어서, 휴대폰에서 누를 곳을 넓힌다.
        방 화면에서 눌러도 확인창 없이 바로 간다. 쿠키로 같은 참여자로 남아서, 뒤로 가기나 방 링크로 돌아오면 그대로다(탭을 닫는 것과 같다).
        <a href="/">가 아니라 Link를 쓴다. 페이지를 새로 불러오지 않고, 개발용 여러 명 테스트 화면에서는 칸 주소(/p/N) 안에 머문다.
      */}
      <h1 className={styles.title}>
        <Link to="/" className={styles.brand}>
          <BowlIcon />
          뭐먹지?
        </Link>
      </h1>
      {/* 단계가 바뀌면 화면 읽기 프로그램이 새 상태를 읽어 준다(role="status") */}
      {status && (
        <span className={styles.status} role="status">
          {status}
        </span>
      )}
    </header>
  )
}

/** 김이 나는 그릇. 파비콘(public/favicon.svg)과 같은 그림이다 */
function BowlIcon() {
  return (
    <svg className={styles.icon} viewBox="0 0 28 28" width="28" height="28" aria-hidden="true">
      <path className={styles.bowl} d="M4 14 H24 C24 20 19.5 24 14 24 C8.5 24 4 20 4 14 Z" />
      <path className={styles.steam} d="M10 10 C9 8 11 7 10 4.5 M14 10 C13 8 15 7 14 4.5 M18 10 C17 8 19 7 18 4.5" />
    </svg>
  )
}
