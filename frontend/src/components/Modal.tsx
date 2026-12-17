import { useEffect, useRef, type ReactNode } from 'react'

/** Native <dialog> modal: focus trapping, Esc-to-close and backdrop come from the browser. */
export function Modal({ title, open, onClose, children }: { title: string; open: boolean; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (open && !dialog.open) dialog.showModal?.()
    if (!open && dialog.open) dialog.close?.()
  }, [open])

  return (
    <dialog
      ref={ref}
      aria-labelledby="modal-title"
      onCancel={(e) => {
        e.preventDefault()
        onClose()
      }}
      className="m-auto w-[min(560px,calc(100vw-32px))] rounded-box border-0 bg-card p-0 text-ink shadow-float backdrop:bg-heading/40"
    >
      {open && (
        <div className="max-h-[85vh] overflow-auto p-6">
          <h2 id="modal-title" className="mb-4 text-20 font-bold text-heading">
            {title}
          </h2>
          {children}
        </div>
      )}
    </dialog>
  )
}
