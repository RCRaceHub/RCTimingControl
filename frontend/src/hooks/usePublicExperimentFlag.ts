import { useQuery } from '@tanstack/react-query';
import { getPublicExperiments } from '@/lib/raceControlApi';
import { publicQueryKeys } from './publicQueryKeys';

/** The experimental switches the spectator pages gate on; the keys match `ExperimentalFeatures.LIVE`. */
export type PublicExperimentKey = 'phoneNav' | 'findMyName' | 'scheduleToday';

/**
 * Whether the experimental feature {@code key} is on, for pages anyone can open (the official's own read needs a
 * sign-in). False while the answer loads or if it cannot be read, so a page shows its current form until it arrives.
 */
export function usePublicExperimentFlag(key: PublicExperimentKey): boolean {
  const { data } = useQuery({
    queryKey: publicQueryKeys.experimental(),
    queryFn: getPublicExperiments,
    staleTime: 60_000,
  });
  return data?.on.includes(key) === true;
}
