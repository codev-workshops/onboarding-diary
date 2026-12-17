import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'

export interface DropdownOption<T extends string> {
  value: T
  label: string
  disabled?: boolean
}

interface DropdownProps<T extends string> {
  label: string
  value: T | null
  options: ReadonlyArray<DropdownOption<T>>
  onChange: (value: T) => void
  placeholder?: string
  error?: string
  /** Visually hide the label (it stays available to assistive tech). */
  hideLabel?: boolean
  disabled?: boolean
}

/** Accessible listbox dropdown per devin_context/design-system/components/DROPDOWN.md. */
export function Dropdown<T extends string>({ label, value, options, onChange, placeholder = 'Select…', error, hideLabel, disabled }: DropdownProps<T>) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [highlight, setHighlight] = useState(-1)
  const rootRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const listRef = useRef<HTMLUListElement>(null)
  const selected = options.find((o) => o.value === value)

  useEffect(() => {
    if (!open) return
    const close = (e: Event) => {
      if (!rootRef.current?.contains(e.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', close)
    listRef.current?.scrollIntoView({ block: 'nearest' })
    return () => document.removeEventListener('mousedown', close)
  }, [open])

  const openList = () => {
    setOpen(true)
    setHighlight(Math.max(0, options.findIndex((o) => o.value === value)))
  }

  const move = (delta: number) => {
    if (!options.some((o) => !o.disabled)) return
    let i = highlight
    do i = (i + delta + options.length) % options.length
    while (options[i].disabled)
    setHighlight(i)
  }

  const choose = (option: DropdownOption<T> | undefined) => {
    if (!option || option.disabled) return
    onChange(option.value)
    setOpen(false)
    triggerRef.current?.focus()
  }

  const onKeyDown = (e: KeyboardEvent) => {
    if (!open) {
      if (['Enter', ' ', 'ArrowDown', 'ArrowUp'].includes(e.key)) {
        e.preventDefault()
        openList()
      }
      return
    }
    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault()
        move(1)
        break
      case 'ArrowUp':
        e.preventDefault()
        move(-1)
        break
      case 'Enter':
      case ' ':
        e.preventDefault()
        choose(options[highlight])
        break
      case 'Escape':
        e.preventDefault()
        setOpen(false)
        break
      case 'Tab':
        setOpen(false)
        break
    }
  }

  return (
    <div className="relative flex flex-col" ref={rootRef}>
      <span id={`${id}-label`} className={hideLabel ? 'sr-only' : 'mb-2 text-14 font-semibold text-heading'}>
        {label}
      </span>
      <button
        ref={triggerRef}
        type="button"
        role="combobox"
        aria-labelledby={`${id}-label`}
        aria-expanded={open}
        aria-controls={`${id}-list`}
        aria-activedescendant={open && highlight >= 0 ? `${id}-opt-${highlight}` : undefined}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `${id}-msg` : undefined}
        disabled={disabled}
        onClick={() => (open ? setOpen(false) : openList())}
        onKeyDown={onKeyDown}
        className={`focus-ring flex w-full items-center justify-between gap-2 rounded-box border bg-card px-4 py-3 text-left text-16 transition-colors cursor-pointer disabled:cursor-not-allowed disabled:text-disabled ${
          error ? 'border-alert' : open ? 'border-brand' : 'border-line'
        } ${selected ? 'text-ink' : 'text-muted'}`}
      >
        <span className="truncate">{selected?.label ?? placeholder}</span>
        <svg aria-hidden="true" viewBox="0 0 12 8" className={`h-2 w-3 shrink-0 fill-none stroke-current text-muted transition-transform ${open ? 'rotate-180' : ''}`}>
          <path d="M1 1.5l5 5 5-5" strokeWidth="1.5" />
        </svg>
      </button>
      {open && (
        <ul ref={listRef} id={`${id}-list`} role="listbox" aria-labelledby={`${id}-label`} className="absolute top-full z-30 mt-1 max-h-60 w-full overflow-auto rounded-box bg-card py-2 shadow-float">
          {options.map((o, i) => (
            <li
              key={o.value}
              id={`${id}-opt-${i}`}
              role="option"
              aria-selected={o.value === value}
              aria-disabled={o.disabled || undefined}
              onMouseEnter={() => setHighlight(i)}
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => choose(o)}
              className={`px-4 py-2 text-14 ${o.disabled ? 'text-disabled cursor-not-allowed' : 'cursor-pointer'} ${
                i === highlight ? 'bg-page' : ''
              } ${o.value === value ? 'font-semibold text-link' : 'text-ink'}`}
            >
              {o.label}
            </li>
          ))}
        </ul>
      )}
      {error && (
        <p id={`${id}-msg`} className="mt-1 text-12 text-alert">
          {error}
        </p>
      )}
    </div>
  )
}
