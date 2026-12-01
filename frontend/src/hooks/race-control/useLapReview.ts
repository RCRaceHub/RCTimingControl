import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getLapReview, splitLap, type LapSplitRequest } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/**
 * The laps of a finished heat with the possible missed laps flagged, and the action that splits one (#956). A split
 * changes the stored result, the history and the lap review, so all three are refetched.
 */
export function useLapReview(raceId: number, options: { enabled?: boolean } = {}) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: raceControlQueryKeys.lapReview(raceId),
    queryFn: () => getLapReview(raceId),
    enabled: options.enabled ?? true,
  });

  const split = useMutation({
    mutationFn: (req: LapSplitRequest) => splitLap(raceId, req),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.lapReview(raceId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.resultSnapshot(raceId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.raceHistory(raceId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.raceResult(raceId) });
    },
  });

  return { ...query, split };
}
