import { forwardRef, useId, useState } from 'react';
import { TextAreaField, type TextAreaFieldProps } from '../../components/ui/TextAreaField';
import { cn } from '../../lib/cn';
import { LazyMarkdown as Markdown } from './LazyMarkdown';

type Tab = 'write' | 'preview';

/** A Markdown textarea with a "Preview" tab showing the sanitized rendering. */
export const MarkdownEditor = forwardRef<
  HTMLTextAreaElement,
  TextAreaFieldProps & { content: string }
>(function MarkdownEditor({ content, error, label, ...props }, ref) {
  const id = useId();
  const [tab, setTab] = useState<Tab>('write');
  const tabButton = (value: Tab, text: string) => (
    <button
      type="button"
      role="tab"
      id={`${id}-${value}-tab`}
      aria-selected={tab === value}
      aria-controls={`${id}-${value}`}
      onClick={() => setTab(value)}
      className={cn(
        'min-h-11 border-b-2 px-3 text-sm font-medium focus-visible:outline-2 focus-visible:outline-indigo-600',
        tab === value
          ? 'border-indigo-600 text-indigo-700'
          : 'border-transparent text-slate-600 hover:text-slate-900',
      )}
    >
      {text}
    </button>
  );

  return (
    <div>
      <div
        role="tablist"
        aria-label={`${label} editor`}
        className="mb-2 flex border-b border-slate-200"
      >
        {tabButton('write', 'Write')}
        {tabButton('preview', 'Preview')}
      </div>
      <div
        role="tabpanel"
        id={`${id}-write`}
        aria-labelledby={`${id}-write-tab`}
        hidden={tab !== 'write'}
      >
        <TextAreaField ref={ref} label={label} rows={12} error={error} {...props} />
      </div>
      <div
        role="tabpanel"
        id={`${id}-preview`}
        aria-labelledby={`${id}-preview-tab`}
        hidden={tab !== 'preview'}
        className="min-h-40 rounded-lg border border-slate-200 p-3"
      >
        {content.trim() ? (
          <Markdown content={content} />
        ) : (
          <p className="text-sm text-slate-500">Nothing to preview yet.</p>
        )}
        {error && (
          <p className="mt-3 text-sm text-red-600">
            {label}: {error}
          </p>
        )}
      </div>
    </div>
  );
});
