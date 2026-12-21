import { NOTE_TAGS_MAX, NoteTag } from '@onboarding-diary/shared';
import { X } from 'lucide-react';
import { type KeyboardEvent, useId, useState } from 'react';
import { cn } from '../../lib/cn';

/**
 * Tags as removable chips. Enter, comma or leaving the field adds the typed tag(s); input is
 * lowercased as you type and checked against the shared tag rules before it becomes a chip.
 */
export function TagInput({
  label,
  value,
  onChange,
  onBlur,
  onPendingTextChange,
  error,
}: {
  label: string;
  value: string[];
  onChange: (tags: string[]) => void;
  onBlur?: () => void;
  /** Whether text not yet turned into a chip (i.e. an invalid tag) is left in the field. */
  onPendingTextChange?: (pending: boolean) => void;
  error?: string;
}) {
  const id = useId();
  const [text, setTextState] = useState('');
  const setText = (next: string) => {
    setTextState(next);
    onPendingTextChange?.(next.trim() !== '');
  };
  const [inputError, setInputError] = useState<string | null>(null);
  const full = value.length >= NOTE_TAGS_MAX;
  const shownError = inputError ?? error;

  /** Adds the comma-separated tags in `raw`; returns false (keeping the text) if one is invalid. */
  const add = (raw: string): boolean => {
    const next = [...value];
    let message: string | null = null;
    for (const tag of raw.split(',').map((t) => t.trim())) {
      if (!tag || next.includes(tag)) continue;
      const parsed = NoteTag.safeParse(tag);
      if (!parsed.success) {
        setInputError(`"${tag}": ${parsed.error.issues[0]?.message}`);
        return false;
      }
      if (next.length >= NOTE_TAGS_MAX) {
        message = `At most ${NOTE_TAGS_MAX} tags`;
        break;
      }
      next.push(tag);
    }
    setInputError(message);
    setText('');
    if (next.length !== value.length) onChange(next);
    return true;
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter' || event.key === ',') {
      event.preventDefault();
      add(text);
    } else if (event.key === 'Backspace' && !text && value.length > 0) {
      onChange(value.slice(0, -1));
    }
  };

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-slate-800">
        {label}
      </label>
      <div
        className={cn(
          'flex min-h-11 flex-wrap items-center gap-1.5 rounded-lg border bg-white px-2 py-1.5',
          'focus-within:outline-2 focus-within:outline-offset-0 focus-within:outline-indigo-600',
          shownError ? 'border-red-500' : 'border-slate-300',
        )}
      >
        <ul aria-label="Selected tags" className="contents">
          {value.map((tag) => (
            <li
              key={tag}
              className="inline-flex items-center gap-0.5 rounded-full bg-indigo-50 py-0.5 pr-0.5 pl-2.5 text-sm text-indigo-800 ring-1 ring-indigo-200 ring-inset"
            >
              {tag}
              <button
                type="button"
                aria-label={`Remove tag ${tag}`}
                onClick={() => onChange(value.filter((t) => t !== tag))}
                className="flex size-6 items-center justify-center rounded-full hover:bg-indigo-100 focus-visible:outline-2 focus-visible:outline-indigo-600"
              >
                <X aria-hidden="true" className="size-3.5" />
              </button>
            </li>
          ))}
        </ul>
        <input
          id={id}
          value={text}
          disabled={full}
          placeholder={full ? '' : value.length ? 'Add another' : 'e.g. architecture'}
          aria-invalid={shownError ? true : undefined}
          aria-describedby={`${id}-hint${shownError ? ` ${id}-error` : ''}`}
          onChange={(e) => {
            const next = e.target.value.toLowerCase();
            if (next.includes(',')) {
              if (!add(next)) setText(next);
            } else {
              setText(next);
              setInputError(null);
            }
          }}
          onKeyDown={onKeyDown}
          onBlur={() => {
            add(text);
            onBlur?.();
          }}
          className="min-w-32 flex-1 border-0 bg-transparent px-1 text-base text-slate-900 outline-none disabled:cursor-not-allowed sm:text-sm"
        />
      </div>
      <p id={`${id}-hint`} className="text-xs text-slate-500">
        {value.length} / {NOTE_TAGS_MAX} tags · lowercase letters, numbers and hyphens · press Enter
        or comma to add
      </p>
      {shownError && (
        <p id={`${id}-error`} className="text-sm text-red-600">
          {shownError}
        </p>
      )}
    </div>
  );
}
