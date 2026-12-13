import { useMutation, useQueryClient } from '@tanstack/react-query';
import { setSessionEvent } from '@/lib/practiceApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/** Sets or clears the event of a practice session, then refreshes the session and its table. */
export function useSetPracticeEvent(sessionId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (eventId: number | null) => setSessionEvent(sessionId, eventId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.session(sessionId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.snapshot(sessionId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.sessions() });
    },
  });
}
