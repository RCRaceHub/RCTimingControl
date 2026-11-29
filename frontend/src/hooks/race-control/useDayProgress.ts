import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { getApiErrorMessage } from '@/lib/errors';
import { getDayProgress, skipDaySpan, type DayProgressDto } from '@/lib/raceControlApi';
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

/** Skips the rest of a day plan span (#882): its races not yet on the grid are abandoned, and the run order and progress reload. */
export function useSkipDaySpan(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (spanId: number) => skipDaySpan(eventId, spanId),
    onSuccess: ({ abandoned }) => {
      toast.success(`Skipped ${abandoned} ${abandoned === 1 ? 'race' : 'races'}.`);
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.dayProgress(eventId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.runOrder(eventId) });
    },
    onError: (err) => toast.error(`Skip failed: ${getApiErrorMessage(err, 'try again.')}`),
  });
}
