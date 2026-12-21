import { useQuery } from '@tanstack/react-query';
import { listAllRecruits, recruitKeys } from '../../lib/users-api';

export function useAllRecruits() {
  return useQuery({ queryKey: recruitKeys.allList, queryFn: listAllRecruits });
}
