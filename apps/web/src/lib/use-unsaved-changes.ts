import { useEffect } from 'react';
import { useBlocker } from 'react-router-dom';

export const UNSAVED_CHANGES_MESSAGE = 'You have unsaved changes. Leave this page?';

const dirtyForms = new Set<object>();

/**
 * For actions that remove the page without a navigation the blocker sees, such as logging out
 * (the auth guard unmounts the form and its blocker before redirecting).
 */
export function confirmDiscardUnsavedChanges(): boolean {
  return dirtyForms.size === 0 || window.confirm(UNSAVED_CHANGES_MESSAGE);
}

/** Asks before leaving a dirty form, both for in-app navigation and for closing the tab. */
export function useUnsavedChangesPrompt(isDirty: boolean): void {
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      isDirty && currentLocation.pathname !== nextLocation.pathname,
  );

  useEffect(() => {
    if (blocker.state !== 'blocked') return;
    if (window.confirm(UNSAVED_CHANGES_MESSAGE)) blocker.proceed();
    else blocker.reset();
  }, [blocker]);

  useEffect(() => {
    if (!isDirty) return;
    const form = {};
    dirtyForms.add(form);
    const onBeforeUnload = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => {
      dirtyForms.delete(form);
      window.removeEventListener('beforeunload', onBeforeUnload);
    };
  }, [isDirty]);
}
