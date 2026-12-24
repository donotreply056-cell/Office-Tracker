import type { ReactNode } from 'react'
import { AlertCircle, LoaderCircle, Search } from 'lucide-react'

export function PageHeading({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string
  title: string
  description?: string
  actions?: ReactNode
}) {
  return (
    <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
      <div>
        {eyebrow && (
          <div className="mb-1 text-[10px] font-semibold uppercase tracking-[0.16em] text-emerald-700">
            {eyebrow}
          </div>
        )}
        <h2 className="text-2xl font-semibold tracking-tight text-slate-950">{title}</h2>
        {description && <p className="mt-1 max-w-2xl text-sm text-slate-500">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

export function Panel({
  children,
  className = '',
}: {
  children: ReactNode
  className?: string
}) {
  return (
    <section className={`rounded-2xl border border-slate-200/80 bg-white shadow-sm ${className}`}>
      {children}
    </section>
  )
}

export function PanelTitle({
  title,
  description,
  action,
}: {
  title: string
  description?: string
  action?: ReactNode
}) {
  return (
    <div className="flex items-start justify-between gap-4 border-b border-slate-100 px-5 py-4">
      <div>
        <h3 className="text-sm font-semibold text-slate-900">{title}</h3>
        {description && <p className="mt-1 text-xs text-slate-500">{description}</p>}
      </div>
      {action}
    </div>
  )
}

export function LoadingState({ label = 'Loading data…' }: { label?: string }) {
  return (
    <div className="flex min-h-40 items-center justify-center gap-2 text-sm text-slate-500">
      <LoaderCircle size={17} className="animate-spin text-emerald-700" />
      {label}
    </div>
  )
}

export function ErrorState({ message }: { message: string }) {
  return (
    <div role="alert" className="flex items-start gap-3 rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800">
      <AlertCircle size={18} className="mt-0.5 shrink-0" />
      <div>
        <div className="font-semibold">Could not load this data</div>
        <div className="mt-1">{message}</div>
      </div>
    </div>
  )
}

export function EmptyState({ title, detail }: { title: string; detail?: string }) {
  return (
    <div className="py-12 text-center">
      <div className="mx-auto mb-3 grid h-10 w-10 place-items-center rounded-full bg-slate-100 text-slate-400">
        <Search size={17} />
      </div>
      <div className="text-sm font-semibold text-slate-700">{title}</div>
      {detail && <div className="mt-1 text-xs text-slate-500">{detail}</div>}
    </div>
  )
}

export function Button({
  children,
  variant = 'primary',
  type = 'button',
  disabled = false,
  onClick,
}: {
  children: ReactNode
  variant?: 'primary' | 'secondary' | 'danger' | 'quiet'
  type?: 'button' | 'submit'
  disabled?: boolean
  onClick?: () => void
}) {
  const styles = {
    primary: 'bg-[#183d2e] text-white hover:bg-[#245640]',
    secondary: 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50',
    danger: 'bg-rose-600 text-white hover:bg-rose-700',
    quiet: 'text-slate-600 hover:bg-slate-100',
  }
  return (
    <button
      type={type}
      disabled={disabled}
      onClick={onClick}
      className={`inline-flex min-h-9 items-center justify-center gap-2 rounded-lg px-3.5 text-xs font-semibold transition disabled:cursor-not-allowed disabled:opacity-50 ${styles[variant]}`}
    >
      {children}
    </button>
  )
}

export function Field({
  label,
  children,
  className = '',
}: {
  label: string
  children: ReactNode
  className?: string
}) {
  return (
    <label className={`block ${className}`}>
      <span className="mb-1.5 block text-xs font-medium text-slate-600">{label}</span>
      {children}
    </label>
  )
}

export function StatusBadge({ value }: { value: string }) {
  const normalized = value.toUpperCase()
  const styles =
    normalized.includes('STALE') || normalized.includes('REJECT')
      ? 'bg-rose-50 text-rose-700'
      : normalized.includes('PENDING') || normalized.includes('SUBMITTED')
        ? 'bg-amber-50 text-amber-800'
        : normalized.includes('APPROV') || normalized.includes('ACTIVE') || normalized === 'PAID'
          ? 'bg-emerald-50 text-emerald-800'
          : 'bg-slate-100 text-slate-600'
  return (
    <span className={`inline-flex rounded-full px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wide ${styles}`}>
      {value.replaceAll('_', ' ')}
    </span>
  )
}

export function TableFrame({
  children,
  className = '',
}: {
  children: ReactNode
  className?: string
}) {
  return <div className={`overflow-x-auto ${className}`}>{children}</div>
}
