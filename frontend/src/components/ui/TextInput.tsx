import type { ComponentProps } from 'react'
import styles from './TextInput.module.css'

/** 메뉴 이름을 쓰는 한 줄 입력칸(제안, 랜덤 선택). 글자가 16px이라 아이폰에서 눌러도 화면이 확대되지 않는다 */
export function TextInput({ className, ...rest }: ComponentProps<'input'>) {
  const classes = [styles.input, className].filter(Boolean).join(' ')
  return <input className={classes} {...rest} />
}
