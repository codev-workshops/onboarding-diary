import { useEffect } from 'react';

/** Sets the browser tab title while mounted and restores the previous one on unmount. */
export function DocumentTitle({ title }: { title: string }) {
  useEffect(() => {
    const previous = document.title;
    document.title = `${title} · Onboarding Diary`;
    return () => {
      document.title = previous;
    };
  }, [title]);
  return null;
}
