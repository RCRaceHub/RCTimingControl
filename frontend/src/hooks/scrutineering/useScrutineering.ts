import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminQueryKeys } from '@/hooks/admin/adminQueryKeys';
import { scrutineeringApi } from '@/lib/scrutineeringApi';
import type { RecordCheckInput, ScrutineeringItem, ScrutineeringMode } from '@/lib/scrutineeringApi';

const keys = adminQueryKeys.scrutineering;

/** The events that collect checks and are open or under way. */
export function useScrutineeringEvents() {
  return useQuery({ queryKey: keys.events(), queryFn: scrutineeringApi.events });
}

/** The open races of an event with their drivers, read again every few seconds so two scrutineers stay in step. */
export function useOpenRaces(eventId: number | undefined) {
  return useQuery({
    queryKey: keys.openRaces(eventId ?? 0),
    queryFn: () => scrutineeringApi.openRaces(eventId as number),
    enabled: eventId !== undefined,
    refetchInterval: 5_000,
  });
}

/** Records one check, then refreshes the open races. */
export function useRecordCheck(eventId: number | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ entryId, input }: { entryId: number; input: RecordCheckInput }) =>
      scrutineeringApi.record(entryId, input),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.openRaces(eventId ?? 0) }),
  });
}

/** A racing class's checklist template. */
export function useScrutineeringTemplate(racingClassId: number) {
  return useQuery({ queryKey: keys.template(racingClassId), queryFn: () => scrutineeringApi.template(racingClassId) });
}

/** Saves a racing class's checklist template. */
export function useSaveScrutineeringTemplate(racingClassId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (items: ScrutineeringItem[]) => scrutineeringApi.saveTemplate(racingClassId, items),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.template(racingClassId) }),
  });
}

/** The BRCA suggestions, read only when asked for. */
export function useLoadSuggestions() {
  return useMutation({ mutationFn: scrutineeringApi.suggestions });
}

/** The event's scrutineering mode. */
export function useScrutineeringMode(eventId: number, enabled: boolean) {
  return useQuery({ queryKey: keys.mode(eventId), queryFn: () => scrutineeringApi.getMode(eventId), enabled });
}

/** Changes the event's scrutineering mode. */
export function useSetScrutineeringMode(eventId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (mode: ScrutineeringMode) => scrutineeringApi.setMode(eventId, mode),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.mode(eventId) }),
  });
}

/** Whether a race is held for scrutineering and who is unchecked; follows the race's state by polling. */
export function useScrutineeringHold(raceId: number | undefined, enabled: boolean) {
  return useQuery({
    queryKey: keys.hold(raceId ?? 0),
    queryFn: () => scrutineeringApi.hold(raceId as number),
    enabled: enabled && raceId !== undefined,
    refetchInterval: 4_000,
  });
}

/** Holds a race by hand or releases it (with a reason when drivers are unchecked). */
export function useScrutineeringHoldActions(raceId: number) {
  const qc = useQueryClient();
  const refresh = () => qc.invalidateQueries({ queryKey: keys.hold(raceId) });
  return {
    hold: useMutation({ mutationFn: () => scrutineeringApi.setHold(raceId), onSuccess: refresh }),
    release: useMutation({
      mutationFn: (reason: string) => scrutineeringApi.releaseHold(raceId, reason),
      onSuccess: refresh,
    }),
  };
}
