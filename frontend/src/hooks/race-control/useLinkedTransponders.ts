import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { getApiErrorMessage } from '@/lib/errors';
import {
  getLinkedTransponders,
  relinkTransponder,
  swapTransponderDrivers,
} from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/**
 * The numbers linked in a race, with Change, Unlink and Swap (#1034), for a race director or admin. The list is read
 * once on opening and again after each change; live timing itself arrives over the race's own topics.
 */
export function useLinkedTransponders(raceId: number, enabled: boolean) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: raceControlQueryKeys.linkedTransponders(raceId),
    queryFn: () => getLinkedTransponders(raceId),
    enabled: enabled && raceId > 0,
    refetchInterval: 10_000,
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.linkedTransponders(raceId) });

  const relink = useMutation({
    mutationFn: (vars: { transponderNumber: string; entryId: number | null }) =>
      relinkTransponder(raceId, vars.transponderNumber, vars.entryId),
    onSuccess: (result, vars) => {
      toast.success(
        vars.entryId === null
          ? `Transponder unlinked. ${result.lapsMoved} lap(s) removed.`
          : `Transponder moved. ${result.lapsMoved} lap(s) moved with it.`,
      );
      refresh();
    },
    onError: (error: Error) => toast.error(getApiErrorMessage(error, 'Could not change the transponder link.')),
  });

  const swap = useMutation({
    mutationFn: (vars: { entryIdA: number; entryIdB: number }) =>
      swapTransponderDrivers(raceId, vars.entryIdA, vars.entryIdB),
    onSuccess: () => {
      toast.success('Laps swapped between the two drivers.');
      refresh();
    },
    onError: (error: Error) => toast.error(getApiErrorMessage(error, 'Could not swap the drivers.')),
  });

  return { ...query, relink, swap };
}
