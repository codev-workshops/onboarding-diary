import { useQuery } from '@tanstack/react-query';
import { listUsers, userKeys } from '../../lib/users-api';

// One page of up to 100 managers covers the MVP's organisation size.
const MANAGERS_QUERY = 'role=MANAGER&pageSize=100';

/** Every manager, active or not, by name: for the manager filter and the assignment field. */
export function useManagers() {
  return useQuery({
    queryKey: userKeys.list(MANAGERS_QUERY),
    queryFn: () => listUsers(MANAGERS_QUERY),
    select: (page) => page.data,
  });
}
