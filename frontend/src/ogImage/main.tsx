// 미리보기 그림 화면(og-image.html)의 시작점. 앱의 시작점(src/main.tsx)과 따로 있어서 배포용 빌드에 들어가지 않는다.
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// 글꼴과 토큰은 앱과 같은 순서로 읽는다(src/main.tsx). 그래야 그림이 앱 화면과 똑같이 나온다
import 'pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css'
import '@fontsource/dongle/700.css'
import '../styles/tokens.css'
import '../styles/base.css'
import { OgImage } from './OgImage'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <OgImage />
  </StrictMode>,
)
