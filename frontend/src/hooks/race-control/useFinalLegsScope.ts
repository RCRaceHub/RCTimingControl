import { useQuery } from '@tanstack/react-query';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import { getFinalLegsScope } from '@/lib/raceControlApi';

/** Which of the event's finals run in legs: the A final only, or every final. */
export function useFinalLegsScope(eventId: number) {
  return useQuery({ queryKey: raceControlQueryKeys.finalLegsScope(eventId), queryFn: () => getFinalLegsScope(eventId) });
}
