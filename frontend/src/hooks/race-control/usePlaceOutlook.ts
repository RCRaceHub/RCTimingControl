import { useQuery } from '@tanstack/react-query';
import { getPlaceOutlook, type PlaceOutlookDto } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

/** Where each driver of an event class is heading while qualifying runs (#553). Polled every 20 seconds while `enabled`. */
export function usePlaceOutlook(eventClassId: number | null, enabled: boolean) {
  return useQuery<PlaceOutlookDto>({
    queryKey: raceControlQueryKeys.placeOutlook(eventClassId ?? -1),
    queryFn: () => getPlaceOutlook(eventClassId!),
    enabled: enabled && eventClassId !== null,
    staleTime: 5_000,
    refetchInterval: 20_000,
  });
}
