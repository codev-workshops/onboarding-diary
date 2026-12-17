import type { ButtonHTMLAttributes, ReactNode } from 'react'

export type ButtonVariant = 'primary' | 'primaryRounded' | 'secondary' | 'tertiary' | 'quaternary'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  size?: 'md' | 'sm'
  icon?: ReactNode
  fullWidth?: boolean
}

const base =
  'focus-ring inline-flex items-center justify-center gap-2 border transition-[background-color,border-color,color,box-shadow] cursor-pointer ' +
  'disabled:cursor-not-allowed disabled:bg-card disabled:border-line disabled:text-disabled disabled:shadow-none'

const variants: Record<ButtonVariant, string> = {
  primary: 'rounded-box border-transparent bg-brand text-on-brand font-semibold enabled:hover:bg-brand-hover enabled:hover:shadow-lift',
  primaryRounded:
    'rounded-full border-transparent bg-brand text-on-brand text-14 font-semibold enabled:hover:bg-brand-hover enabled:hover:shadow-lift',
  secondary: 'rounded-box border-brand-light bg-transparent text-on-brand enabled:hover:border-card',
  tertiary: 'rounded-box border-line bg-card text-muted enabled:hover:border-heading enabled:hover:text-heading',
  quaternary: 'rounded-box border-transparent bg-alert text-on-brand font-semibold enabled:hover:bg-alert-hover enabled:hover:shadow-lift-alert',
}

export function Button({ variant = 'primary', size = 'md', icon, fullWidth, className = '', type = 'button', children, ...rest }: ButtonProps) {
  const small = size === 'sm' && variant === 'tertiary'
  const padding = variant === 'primaryRounded' ? 'px-4 py-2' : small ? 'px-4 py-2 text-14' : 'px-6 py-3 text-16'
  return (
    <button type={type} className={`${base} ${variants[variant]} ${padding} ${fullWidth ? 'w-full' : ''} ${className}`} {...rest}>
      {icon && <span aria-hidden="true">{icon}</span>}
      {children}
    </button>
  )
}
