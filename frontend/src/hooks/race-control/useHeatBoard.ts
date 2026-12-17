import { useMutation, useQueryClient } from '@tanstack/react-query';
import { applyHeatLayout, setHeatLock, type HeatLayoutStep } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/** Applies the heat organiser's staged changes in one go; refreshes everything race control shows (#1115). */
export function useApplyHeatLayout() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (steps: HeatLayoutStep[]) => applyHeatLayout(steps),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.all }),
  });
}

/** Locks or unlocks a heat, or one driver in it, at once (#1119); refreshes race control. */
export function useSetHeatLock() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (v: { raceId: number; entryId?: number; locked: boolean }) =>
      setHeatLock(v.raceId, { entryId: v.entryId, locked: v.locked }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.all }),
  });
}
