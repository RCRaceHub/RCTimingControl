import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { getApiErrorMessage } from '@/lib/errors';
import { getDayProgress, skipDaySpan, type DayProgressDto } from '@/lib/raceControlApi';
import { createSession, startSession } from '@/lib/practiceApi';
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

/**
 * Starts the open practice session for a free practice span of the day plan: makes a session tied to the span and
 * starts it, then the screen goes to it. A race running stops it with the server's message.
 */
export function useStartDayPractice(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ spanId, name }: { spanId: number; name: string }) => {
      // The span keeps one open session, so this may be one already started
      const session = await createSession({ name, eventId, daySpanId: spanId });
      return session.status === 'IDLE' ? startSession(session.id) : session;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.dayProgress(eventId) });
    },
    onError: (err) => toast.error(`Could not start practice: ${getApiErrorMessage(err, 'try again.')}`),
  });
}
