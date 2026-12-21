import { useEffect } from 'react';

/** Names the browser tab after the current page, so tabs, history and screen readers can tell pages apart. */
export function DocumentTitle({ title }: { title: string }) {
  useEffect(() => {
    document.title = `${title} · Onboarding Diary`;
  }, [title]);
  return null;
}
