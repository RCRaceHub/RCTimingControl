import { useMutation, useQueryClient } from '@tanstack/react-query';
import { marshalAdjustment } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/**
 * Adds or takes off one lap for a car on a live row by hand (a marshal lap, experiment "Marshal laps"). The server
 * books it against the entry's primary transponder, recalculates the positions and rebroadcasts them, so the row
 * updates by itself; only the race's history list is asked for again.
 */
export function useMarshalLap(raceId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (req: { entryId: number; lapDelta: 1 | -1 }) => marshalAdjustment(raceId, req),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.raceHistory(raceId) }),
  });
}
