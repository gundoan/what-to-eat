import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
// 글꼴: 화면에 나온 글자가 든 조각만 내려받는다(결정 72번). 본문 Pretendard, 제목 동글(굵기 700만).
import 'pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css'
import '@fontsource/dongle/700.css'
// 디자인 토큰(CSS 변수) → 기본 모양 → 아직 CSS Modules로 옮기지 않은 화면의 공통 모양 순서로 읽는다.
import './styles/tokens.css'
import './styles/base.css'
import './index.css'
import App from './App.tsx'
import { panelBase } from './devPanel'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {/* 여러 명 테스트 화면의 칸 안이면 화면 주소가 /p/N으로 시작한다(개발 중에만). */}
    <BrowserRouter basename={panelBase || undefined}>
      <App />
    </BrowserRouter>
  </StrictMode>,
)
