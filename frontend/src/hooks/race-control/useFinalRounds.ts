import { useQuery } from '@tanstack/react-query';
import { getFinalRounds } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/** The combined result of each class of the event that runs its finals in rounds. */
export function useFinalRounds(eventId: number, { enabled }: { enabled: boolean }) {
  return useQuery({
    queryKey: raceControlQueryKeys.finalRounds(eventId),
    queryFn: () => getFinalRounds(eventId),
    enabled,
    staleTime: 30_000,
  });
}
