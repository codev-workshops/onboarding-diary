import { X } from 'lucide-react';
import { type ReactNode, useEffect, useId, useRef } from 'react';
import { cn } from '../../lib/cn';
import { Button } from './Button';

const FOCUSABLE = 'a[href], button:not([disabled]), input, select, textarea, [tabindex="0"]';

/**
 * Modal dialog: Esc and backdrop close it, Tab stays inside, and focus returns to the opener.
 * `sheet` slides up from the bottom on phones and is centred from 640 px.
 */
export function Dialog({
  title,
  onClose,
  children,
  variant = 'center',
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
  variant?: 'center' | 'sheet';
}) {
  const panelRef = useRef<HTMLDivElement>(null);
  const titleId = useId();
  // Parents often pass a new `onClose` each render; reading it from a ref keeps the effect
  // below from re-running and moving focus back to the first field.
  const onCloseRef = useRef(onClose);
  useEffect(() => {
    onCloseRef.current = onClose;
  });

  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null;
    const panel = panelRef.current!;
    (
      panel.querySelector<HTMLElement>('[data-autofocus]') ??
      panel.querySelector<HTMLElement>(FOCUSABLE)
    )?.focus();

    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onCloseRef.current();
      if (event.key !== 'Tab') return;
      const items = [...panel.querySelectorAll<HTMLElement>(FOCUSABLE)];
      const first = items[0];
      const last = items.at(-1);
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last?.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first?.focus();
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      opener?.focus();
    };
  }, []);

  return (
    <div
      className={cn(
        'fixed inset-0 z-50 flex justify-center p-0 sm:items-center sm:p-4',
        variant === 'sheet' ? 'items-end' : 'items-center p-4',
      )}
    >
      <div aria-hidden="true" className="absolute inset-0 bg-slate-900/40" onClick={onClose} />
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className={cn(
          'relative max-h-[90dvh] w-full overflow-y-auto bg-white p-5 shadow-xl sm:max-w-md sm:rounded-xl',
          variant === 'sheet'
            ? 'rounded-t-2xl pb-[max(1.25rem,env(safe-area-inset-bottom))]'
            : 'rounded-xl',
        )}
      >
        <div className="mb-4 flex items-center justify-between gap-2">
          <h2 id={titleId} className="text-base font-semibold text-slate-900">
            {title}
          </h2>
          <Button variant="ghost" aria-label="Close" className="-mr-2 px-3" onClick={onClose}>
            <X aria-hidden="true" className="size-5" />
          </Button>
        </div>
        {children}
      </div>
    </div>
  );
}

export function ConfirmDialog({
  title,
  message,
  confirmLabel,
  onConfirm,
  onCancel,
  isLoading,
}: {
  title: string;
  message: ReactNode;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
  isLoading?: boolean;
}) {
  return (
    <Dialog title={title} onClose={onCancel}>
      <p className="text-sm text-slate-700">{message}</p>
      <div className="mt-6 flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variant="secondary" onClick={onCancel} data-autofocus>
          Cancel
        </Button>
        <Button variant="danger" onClick={onConfirm} isLoading={isLoading}>
          {confirmLabel}
        </Button>
      </div>
    </Dialog>
  );
}
