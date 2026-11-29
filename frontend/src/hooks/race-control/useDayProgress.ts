import { useQuery } from '@tanstack/react-query';
import { getDayProgress, type DayProgressDto } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/**
 * Where the day is against its plan (#882). Polled every 15 seconds, or every 5 while auto run is moving races on,
 * since the figures change as races finish.
 */
export function useDayProgress(eventId: number | null, fast = false) {
  return useQuery<DayProgressDto>({
    queryKey: raceControlQueryKeys.dayProgress(eventId ?? -1),
    queryFn: () => getDayProgress(eventId!),
    enabled: eventId !== null,
    staleTime: 2_000,
    refetchInterval: fast ? 5_000 : 15_000,
  });
}
