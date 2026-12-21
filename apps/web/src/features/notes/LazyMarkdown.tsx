import { lazy, Suspense } from 'react';
import { Spinner } from '../../components/ui/Spinner';

// The Markdown renderer is a large dependency only note pages need; load it on demand.
const Markdown = lazy(() => import('./Markdown').then((m) => ({ default: m.Markdown })));

export function LazyMarkdown(props: { content: string; className?: string }) {
  return (
    <Suspense
      fallback={
        <div role="status" className={props.className}>
          <Spinner className="size-5 text-slate-400" />
          <span className="sr-only">Loading…</span>
        </div>
      }
    >
      <Markdown {...props} />
    </Suspense>
  );
}
