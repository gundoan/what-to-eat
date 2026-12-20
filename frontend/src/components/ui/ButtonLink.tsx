import { Link, type LinkProps } from 'react-router'
import styles from './Button.module.css'

type Props = LinkProps & {
  /** Button과 같은 모양. 링크는 다른 화면으로 옮겨 갈 때만 쓰므로 두 가지만 둔다 */
  variant?: 'primary' | 'secondary'
}

/** 버튼처럼 보이는 링크(다른 화면으로 옮겨 간다). 모양은 Button과 같다 */
export function ButtonLink({ variant = 'secondary', className, ...rest }: Props) {
  const classes = [styles.button, styles[variant], className].filter(Boolean).join(' ')
  return <Link className={classes} {...rest} />
}
