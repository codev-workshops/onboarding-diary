import { createContext, useContext, useMemo } from 'react';
import { ApiError } from '../../lib/api';

/**
 * Whose entries the entry pages show. A recruit sees their own at `/tasks` etc.; managers and
 * admins see a recruit's read-only at `/recruits/:recruitId/tasks` etc. (spec §7.6).
 */
export interface EntryScope {
  ownerId?: string;
  basePath: string;
  readOnly: boolean;
}

export const EntryScopeContext = createContext<EntryScope>({ basePath: '', readOnly: false });

export function useEntryScope() {
  const scope = useContext(EntryScopeContext);
  return useMemo(() => {
    const { ownerId, basePath } = scope;
    return {
      ...scope,
      path: (path: string) => `${basePath}${path}`,
      /** Adds `ownerId` to an entry list query. */
      withOwner: (query: string) =>
        ownerId ? [`ownerId=${ownerId}`, query].filter(Boolean).join('&') : query,
      /** A `select` for entry queries: another user's entry under this recruit is "not found". */
      ensureOwner: <T extends { owner: { id: string } }>(entry: T): T => {
        if (ownerId && entry.owner.id !== ownerId) {
          throw new ApiError(404, 'NOT_FOUND', 'Not found');
        }
        return entry;
      },
    };
  }, [scope]);
}
