import type { ComponentProps } from 'react'
import styles from './Button.module.css'

type Variant = 'primary' | 'secondary' | 'text' | 'quiet'

type Props = ComponentProps<'button'> & {
  /**
   * primary: 그 화면에서 가장 중요한 버튼 하나(시작, 제출 등).
   * secondary: 나머지 큰 버튼. text: 밑줄 글자 버튼(링크 복사처럼 자주 안 누르는 것).
   * quiet: 낮고 옅은 버튼. 방장 카드 안의 "다음 단계로"처럼 가끔만 누르는 것.
   */
  variant?: Variant
}

/** 공통 버튼. type을 정하지 않으면 "button"이라, 폼 안에 두어도 실수로 폼을 제출하지 않는다. */
export function Button({ variant = 'secondary', type = 'button', className, ...rest }: Props) {
  const classes = [styles.button, styles[variant], className].filter(Boolean).join(' ')
  return <button type={type} className={classes} {...rest} />
}
