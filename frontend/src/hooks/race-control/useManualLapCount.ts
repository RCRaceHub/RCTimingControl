import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { countManualLap, getManualTaps, getRaceEntries, undoManualLap } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/**
 * What the tap page needs to count laps by hand (#956): the heat's cars, the taps made so far, and the actions that
 * count a lap for a car and take the latest tap back. Live laps come from {@code useLiveTiming}, which the page uses
 * beside this.
 */
export function useManualLapCount(raceId: number) {
  const queryClient = useQueryClient();
  const entries = useQuery({
    queryKey: raceControlQueryKeys.raceEntries(raceId),
    queryFn: () => getRaceEntries(raceId),
    enabled: raceId > 0,
  });
  const taps = useQuery({
    queryKey: raceControlQueryKeys.manualTaps(raceId),
    queryFn: () => getManualTaps(raceId),
    enabled: raceId > 0,
    refetchInterval: 5_000,
  });
  const refreshTaps = () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.manualTaps(raceId) });

  const count = useMutation({
    mutationFn: (entryId: number) => countManualLap(raceId, entryId),
    onSuccess: refreshTaps,
  });
  const undo = useMutation({
    mutationFn: (tapId?: number) => undoManualLap(raceId, tapId),
    onSuccess: refreshTaps,
  });

  return { entries, taps, count, undo };
}
