import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  dismissJumpStart,
  approveWrongHeat,
  disapproveWrongHeat,
  callGrid,
  startRace,
  stopRace,
  finishRace,
  abandonRace,
  restartRace,
  moveRaceLater,
  skipToRace,
  marshalAdjustment,
  raiseIncident,
  applyPenalty,
  recordMarshalAbsent,
  applyMarshalPenalty,
  type MarshalAdjustmentRequest,
  type IncidentReportRequest,
  type PenaltyRequest,
  type MarshalAbsenceRequest,
  type MarshalPenaltyRequest,
} from '@/lib/raceControlApi';
import { raceControlQueryKeys } from './raceControlQueryKeys';

export function useRaceStateMutations(raceId: number, eventId: number) {
  const queryClient = useQueryClient();

  const invalidateRunOrder = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.runOrder(eventId) });

  // Every command leaves a row in the race's history
  const invalidateHistory = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.raceHistory(raceId) });

  // Calling the grid fixes how the race starts, so the start type and call order are read afresh
  const invalidateReadiness = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.preRaceReadiness(raceId) });

  const invalidateQualifying = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.qualifying(eventId) });

  // Approving puts the driver on the race, so the race's entry list is stale
  const invalidateEntries = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.raceEntries(raceId) });

  const invalidateSnapshot = () =>
    queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.resultSnapshot(raceId) });

  return {
    callGrid: useMutation({
      mutationFn: () => callGrid(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateHistory(); invalidateReadiness(); },
    }),
    start: useMutation({
      mutationFn: () => startRace(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateHistory(); },
    }),
    stop: useMutation({
      mutationFn: () => stopRace(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateHistory(); },
    }),
    finish: useMutation({
      mutationFn: () => finishRace(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateSnapshot(); invalidateHistory(); },
    }),
    abandon: useMutation({
      mutationFn: () => abandonRace(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateSnapshot(); invalidateHistory(); },
    }),
    restart: useMutation({
      mutationFn: () => restartRace(raceId),
      onSuccess: () => { invalidateRunOrder(); invalidateSnapshot(); invalidateHistory(); },
    }),
    // Restarting first when asked (a heat the decoder restart spoiled), then putting the race after another one
    runLater: useMutation({
      mutationFn: async (req: { afterRaceId: number; restartFirst: boolean }) => {
        if (req.restartFirst) await restartRace(raceId);
        await moveRaceLater(raceId, req.afterRaceId);
      },
      onSettled: () => { invalidateRunOrder(); invalidateSnapshot(); invalidateHistory(); },
    }),
    marshalAdj: useMutation({
      mutationFn: (req: MarshalAdjustmentRequest) => marshalAdjustment(raceId, req),
      onSuccess: invalidateHistory,
    }),
    incident: useMutation({
      mutationFn: (req: IncidentReportRequest) => raiseIncident(raceId, req),
      onSuccess: invalidateHistory,
    }),
    // After the finish a penalty changes the stored result, so a cached copy is stale (#107)
    penalty: useMutation({
      mutationFn: (req: PenaltyRequest) => applyPenalty(raceId, req),
      onSuccess: () => { invalidateSnapshot(); invalidateHistory(); },
    }),
    // Live timing is told by the server, which pushes the new jump start list; the history gains the audit row
    dismissJumpStart: useMutation({
      mutationFn: (entryId: number) => dismissJumpStart(raceId, entryId),
      onSuccess: invalidateHistory,
    }),
    // The server pushes the new flag list; approving also changes the live positions and the race's history
    approveWrongHeat: useMutation({
      mutationFn: (transponderNumber: string) => approveWrongHeat(raceId, transponderNumber),
      onSuccess: () => { invalidateHistory(); invalidateEntries(); },
    }),
    disapproveWrongHeat: useMutation({
      mutationFn: (transponderNumber: string) => disapproveWrongHeat(raceId, transponderNumber),
      onSuccess: invalidateHistory,
    }),
    marshalAbsent: useMutation({
      mutationFn: (req: MarshalAbsenceRequest) => recordMarshalAbsent(raceId, req),
      onSuccess: () => { invalidateHistory(); invalidateReadiness(); },
    }),
    // A penalty changes the qualifying order or a final's result, so cached copies of both are stale
    marshalPenalty: useMutation({
      mutationFn: (req: MarshalPenaltyRequest) => applyMarshalPenalty(raceId, req),
      onSuccess: () => { invalidateSnapshot(); invalidateHistory(); invalidateQualifying(); invalidateReadiness(); },
    }),
    skipTo: useMutation({
      mutationFn: ({ sourceRaceId, targetRaceId }: { sourceRaceId: number; targetRaceId: number }) =>
        skipToRace(sourceRaceId, targetRaceId),
      onSuccess: () => { invalidateRunOrder(); invalidateHistory(); },
    }),
  };
}
