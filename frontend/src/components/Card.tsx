import type { ReactNode } from 'react'

export function Card({ title, actions, children, className = '' }: { title?: string; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`rounded-box bg-card p-6 shadow-float ${className}`}>
      {(title || actions) && (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          {title && <h2 className="text-16 font-bold text-heading">{title}</h2>}
          {actions}
        </div>
      )}
      {children}
    </section>
  )
}

export function PageHeader({ title, subtitle, actions }: { title: string; subtitle?: string; actions?: ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
      <div>
        <h1 className="text-20 font-bold text-heading">{title}</h1>
        {subtitle && <p className="mt-1 text-14 text-muted">{subtitle}</p>}
      </div>
      {actions}
    </div>
  )
}

export function ErrorBanner({ message }: { message: string | null }) {
  if (!message) return null
  return (
    <p role="alert" className="mb-4 rounded-box border border-alert bg-card px-4 py-3 text-14 text-alert">
      {message}
    </p>
  )
}
