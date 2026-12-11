import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { getDriverVoiceStatus } from '@/lib/boardsApi';
import { setDriverVoice } from '@/lib/raceControlApi';
import { getApiErrorMessage } from '@/lib/errors';
import { publicQueryKeys } from '@/hooks/publicQueryKeys';

/**
 * Whether spoken driver cues are on for a race and the director's switch for it (driver voice experiment, #1007).
 * {@code enabled} is false while the answer loads.
 */
export function useDriverVoiceRace(raceId: number, active: boolean) {
  const queryClient = useQueryClient();
  const key = publicQueryKeys.boards.driverVoiceStatus(raceId);
  const status = useQuery({ queryKey: key, queryFn: () => getDriverVoiceStatus(raceId), enabled: active });
  const toggle = useMutation({
    mutationFn: (enabled: boolean) => setDriverVoice(raceId, enabled),
    onSuccess: data => queryClient.setQueryData(key, data),
    onError: err => toast.error(getApiErrorMessage(err, 'Could not change driver voice for this race.')),
  });
  return { enabled: status.data?.enabled === true, loading: status.isPending, toggle: toggle.mutate, pending: toggle.isPending };
}
