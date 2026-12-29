import { Character } from '../components/scene/Character'
import { ResultLandscape } from '../components/scene/Landscape'
import { CHARACTER_BOX, SCENE_BOX, characterColors, characterKind, crowdSlots } from '../utils/crowd'
import styles from './OgImage.module.css'

/** 그릇 둘레에 세울 캐릭터 수. 8명이면 그릇 양옆에 넷씩 선다 */
const CROWD = 8
/**
 * 캐릭터 모양과 색을 정하는 값. 앱에서는 방마다, 보는 사람마다 무작위다.
 * 그림에서는 여러 값을 찍어 보고, 세 모양(만두, 조약돌, 떡)과 따뜻한 색·차가운 색이 고루 섞인 값으로 고정했다.
 */
const SEED = 0

/**
 * 카톡 등에 링크를 보냈을 때 미리보기에 나오는 그림(1200×600). og-image.html에서 이 화면을 찍어서 public/og-image.png로 쓴다.
 * 결과 화면의 풍경(그릇이 열린 돗자리)과 캐릭터를 앱과 같은 부품으로 그리고, 하늘에 서비스 이름을 쓴다.
 */
export function OgImage() {
  const box = SCENE_BOX.result
  return (
    <div className={styles.frame}>
      <div className={styles.scene}>
        <ResultLandscape />
        {crowdSlots('result')
          .slice(0, CROWD)
          .map((slot, index) => {
            // 캐릭터 칸의 위치와 크기: 풍경에 대한 비율(%). components/scene/Scene.tsx의 spotStyle과 같은 계산이다
            const width = CHARACTER_BOX.width * slot.scale
            const height = CHARACTER_BOX.height * slot.scale
            return (
              <div
                key={index}
                className={styles.spot}
                style={{
                  left: `${((slot.x - width / 2) / box.width) * 100}%`,
                  top: `${((slot.y - height) / box.height) * 100}%`,
                  width: `${(width / box.width) * 100}%`,
                  height: `${(height / box.height) * 100}%`,
                  zIndex: 10 - slot.row,
                }}
              >
                <Character kind={characterKind(index, SEED)} colors={characterColors(index, SEED)} walking={false} />
              </div>
            )
          })}
      </div>
      <div className={styles.title}>
        <h1 className={styles.name}>뭐먹지?</h1>
        <p className={styles.tagline}>익명 투표로 메뉴 정하기</p>
      </div>
    </div>
  )
}
