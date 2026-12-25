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

/** The last finished races with their after-the-race items, read again every few seconds. */
export function usePostRaceRaces(eventId: number | undefined) {
  return useQuery({
    queryKey: keys.postRace(eventId ?? 0),
    queryFn: () => scrutineeringApi.postRace(eventId as number),
    enabled: eventId !== undefined,
    refetchInterval: 5_000,
  });
}

/** Records a post-race check, then refreshes the post-race list and the flags it may have raised. */
export function useRecordPostRaceCheck(eventId: number | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ entryId, input }: { entryId: number; input: RecordCheckInput }) =>
      scrutineeringApi.record(entryId, { ...input, postRace: true }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: keys.postRace(eventId ?? 0) });
      qc.invalidateQueries({ queryKey: keys.flags(eventId ?? 0) });
    },
  });
}

/** Every flag of an event, newest first, read again every few seconds. */
export function useScrutineeringFlags(eventId: number | undefined, enabled = true) {
  return useQuery({
    queryKey: keys.flags(eventId ?? 0),
    queryFn: () => scrutineeringApi.flags(eventId as number),
    enabled: enabled && eventId !== undefined,
    refetchInterval: 5_000,
  });
}

/** Flags a car for a recheck, or confirms, dismisses or clears a flag; refreshes the flags and the open races. */
export function useFlagActions(eventId: number | undefined) {
  const qc = useQueryClient();
  const refresh = () => {
    qc.invalidateQueries({ queryKey: keys.flags(eventId ?? 0) });
    qc.invalidateQueries({ queryKey: keys.openRaces(eventId ?? 0) });
    qc.invalidateQueries({ queryKey: ['scrutineering', 'hold'] });
  };
  return {
    raiseRecheck: useMutation({
      mutationFn: ({ entryId, note }: { entryId: number; note?: string }) => scrutineeringApi.raiseRecheck(entryId, note),
      onSuccess: refresh,
    }),
    decide: useMutation({
      mutationFn: ({ flagId, action, note }: { flagId: number; action: 'dismiss' | 'clear'; note?: string }) =>
        scrutineeringApi.decideFlag(flagId, action, note),
      onSuccess: refresh,
    }),
    penalise: useMutation({
      mutationFn: ({ flagId, penaltyType, value }: { flagId: number; penaltyType: 'LAP' | 'TIME'; value: number }) =>
        scrutineeringApi.penaliseFlag(flagId, penaltyType, value),
      onSuccess: refresh,
    }),
  };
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
