import { useQuery } from '@tanstack/react-query';
import { getPublicExperiments } from '@/lib/raceControlApi';
import { publicQueryKeys } from './publicQueryKeys';

/** The experimental switches the spectator pages gate on; the keys match `ExperimentalFeatures.LIVE`. */
export type PublicExperimentKey = 'phoneNav' | 'findMyName' | 'scheduleToday' | 'landingChooser' | 'driverVoice' | 'overlayClock' | 'publicPractice';

/**
 * The spectator switches that are on, for pages anyone can open (the official's own read needs a sign-in).
 * {@code isPending} is true until the first answer or failure, for a page that must not decide before it knows.
 * Pass {@code enabled = false} to skip the request.
 */
export function usePublicExperiments(enabled = true) {
  return useQuery({
    queryKey: publicQueryKeys.experimental(),
    queryFn: getPublicExperiments,
    staleTime: 60_000,
    retry: false,
    enabled,
  });
}

/**
 * Whether the experimental feature {@code key} is on. False while the answer loads or if it cannot be read, so a
 * page shows its current form until it arrives. Pass {@code enabled = false} to skip the request on a page that
 * does not use the switch.
 */
export function usePublicExperimentFlag(key: PublicExperimentKey, enabled = true): boolean {
  const { data } = usePublicExperiments(enabled);
  return data?.on.includes(key) === true;
}
