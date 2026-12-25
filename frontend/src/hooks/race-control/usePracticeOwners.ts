import { useQuery } from '@tanstack/react-query';

import { getTransponderOwners } from '@/lib/practiceApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/** The drivers who have had a transponder number, newest use first, for the name dialog's suggestions (#1177). */
export function usePracticeOwners(number: string, enabled: boolean) {
  return useQuery({
    queryKey: raceControlQueryKeys.practice.owners(number),
    queryFn: () => getTransponderOwners(number),
    enabled,
  });
}
