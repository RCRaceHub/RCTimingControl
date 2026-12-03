import { useMemo, useState } from 'react';
import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useHelpContent } from '@/context/HelpContext';
import { RefereeHelp } from '@/help/RefereeHelp';
import { useRunOrder } from '@/hooks/race-control/useRunOrder';
import { useRaceStateMutations } from '@/hooks/race-control/useRaceStateMutations';
import { useJumpStarts } from '@/hooks/race-control/useJumpStarts';
import { useRaceClock } from '@/hooks/race-control/useRaceClock';
import { LiveTimingPanel } from './panels/LiveTimingPanel';
import { IncidentDialog } from './dialogs/IncidentDialog';
import { ReportDialog } from './dialogs/ReportDialog';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { PenaltyDialog } from './dialogs/PenaltyDialog';
import { RunOrderPanel } from './panels/RunOrderPanel';
import { RaceHistoryPanel } from './panels/RaceHistoryPanel';
import { RaceClockDisplay } from './panels/RaceClockDisplay';
import { RaceStateChip } from '@/components/RaceStateChip';
import { Button } from '@/components/ui/button';
import { Separator } from '@/components/ui/separator';
import { useBattles } from '@/hooks/race-control/useBattles';
import { BattlesPanel } from './panels/BattlesPanel';
import { gainingFastEntryIds } from '@/lib/battles';
import { JumpStartAlert } from './referee/JumpStartAlert';
import { WrongHeatAlert } from './panels/WrongHeatAlert';
import { useWrongHeat } from '@/hooks/race-control/useWrongHeat';
import { getRaceEntries } from '@/lib/raceControlApi';
import type { IncidentReportRequest, PenaltyRequest } from '@/lib/raceControlApi';
import { getApiErrorMessage } from '@/lib/errors';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';

export default function RefereePage() {
  const { eventId: eventIdStr } = useParams<{ eventId: string }>();
  const eventId = Number(eventIdStr);

  useHelpContent(RefereeHelp);

  const {
    data: runOrder = [],
    isLoading: runOrderLoading,
    isError: runOrderFailed,
  } = useRunOrder(eventId || null, true);
  // The race the referee picked by hand; while null the page follows the live race
  const [pinnedRaceId, setPinnedRaceId] = useState<number | null>(null);
  // The race being followed; stays on the last one between races so the screen does not go blank
  const [followedRaceId, setFollowedRaceId] = useState<number | null>(null);
  // Experiment: one Report dialog in place of the separate Incident and Penalty dialogs
  const reportDialog = useExperimentFlag('reportDialog');
  const [reportOpen, setReportOpen] = useState(false);
  const [reportEntryId, setReportEntryId] = useState<number | undefined>(undefined);
  const [incidentOpen, setIncidentOpen] = useState(false);
  const [penaltyOpen, setPenaltyOpen] = useState(false);
  // The driver the penalty form opens on, when it was opened from a jump start alert
  const [penaltyEntryId, setPenaltyEntryId] = useState<number | undefined>(undefined);
  // The driver the incident form opens on, when it was opened from a row
  const [incidentEntryId, setIncidentEntryId] = useState<number | undefined>(undefined);

  // Follow the race in progress as the run order moves on (adjusting state while rendering rather than
  // in an effect). Before any race is live, open on the first race not yet finished. The followed race
  // holds still while a dialog is open, so a half-written penalty or incident is never moved to another race.
  const live = runOrder.find((r) => r.status === 'RUNNING' || r.status === 'STOPPED');
  const firstOpen = runOrder.find((r) => r.status !== 'FINISHED') ?? runOrder[0];
  const next = live ?? (followedRaceId === null ? firstOpen : undefined);
  if (next && next.raceId !== followedRaceId && !incidentOpen && !penaltyOpen) {
    setFollowedRaceId(next.raceId);
  }
  // A pin on a race that has left the run order (rounds regenerated) no longer holds
  const pinnedValid = pinnedRaceId !== null && runOrder.some((r) => r.raceId === pinnedRaceId);
  const selectedRaceId = pinnedValid ? pinnedRaceId : followedRaceId;
  const following = !pinnedValid;

  // Picking the race that is already being followed keeps following it
  function onSelectRace(raceId: number) {
    setPinnedRaceId(raceId === live?.raceId ? null : raceId);
  }

  // Drivers to pick from come from the race's entries, not live timing: live timing is empty once
  // the race has finished, and leaves out a car that has not been timed yet (#107)
  const { data: raceEntries = [] } = useQuery({
    queryKey: raceControlQueryKeys.raceEntries(selectedRaceId),
    queryFn: () => getRaceEntries(selectedRaceId!),
    enabled: selectedRaceId !== null,
  });
  const drivers = raceEntries.map((e) => ({ entryId: e.entryId, driverName: e.racerName, carNumber: e.carNumber }));

  // Cars running close together (#505); the chasers gaining fast get their table row tinted
  const battleGroups = useBattles(selectedRaceId);
  const highlightEntryIds = useMemo(() => gainingFastEntryIds(battleGroups), [battleGroups]);

  // Cars that left before their turn in a stagger start
  const jumpStarts = useJumpStarts(selectedRaceId);
  const jumpStartEntryIds = useMemo(() => new Set(jumpStarts.map((j) => j.entryId)), [jumpStarts]);

  // Drivers seen in a heat they are not in
  const wrongHeat = useWrongHeat(selectedRaceId);

  const selectedRace = runOrder.find((r) => r.raceId === selectedRaceId);
  const mutations = useRaceStateMutations(selectedRaceId ?? 0, eventId);
  const { clock: raceClock, readAt: raceClockReadAt } = useRaceClock(selectedRaceId, selectedRace?.status);

  function onDismissJumpStart(entryId: number) {
    mutations.dismissJumpStart.mutate(entryId, {
      onSuccess: () => toast.success('Jump start dismissed; no action taken'),
      onError: (e) => toast.error(getApiErrorMessage(e, 'The jump start could not be dismissed. Try again.')),
    });
  }

  function onWrongHeatDecision(decision: 'approve' | 'disapprove', transponderNumber: string) {
    const mutation = decision === 'approve' ? mutations.approveWrongHeat : mutations.disapproveWrongHeat;
    mutation.mutate(transponderNumber, {
      onSuccess: () => toast.success(decision === 'approve'
        ? 'Driver added to this race and their laps counted'
        : 'Driver kept out of this race'),
      onError: (e) => toast.error(getApiErrorMessage(e, 'The decision could not be saved. Try again.')),
    });
  }

  function onIncident(req: IncidentReportRequest) {
    mutations.incident.mutate(req, {
      onSuccess: () => { toast.success('Incident report raised'); setIncidentOpen(false); },
      onError: (e) => toast.error(getApiErrorMessage(e, 'The incident report could not be raised. Try again.')),
    });
  }

  function onPenalty(req: PenaltyRequest) {
    mutations.penalty.mutate(req, {
      onSuccess: () => {
        toast.success(
          selectedRace?.status === 'FINISHED'
            ? 'Penalty applied; the result will be recalculated'
            : 'Penalty applied',
        );
        setPenaltyOpen(false);
      },
      onError: (e) => toast.error(getApiErrorMessage(e, 'The penalty could not be applied. Try again.')),
    });
  }

  return (
    <div className="flex h-full">
      <aside className="w-56 shrink-0 border-r overflow-y-auto">
        <div className="px-4 py-3 border-b">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
            Run Order
          </p>
        </div>
        {runOrderLoading ? (
          <p className="p-4 text-sm text-muted-foreground">Loading the run order…</p>
        ) : runOrderFailed && runOrder.length === 0 ? (
          <p className="p-4 text-sm text-muted-foreground">
            The run order could not be loaded. It will try again shortly.
          </p>
        ) : (
          <RunOrderPanel
            items={runOrder}
            selectedRaceId={selectedRaceId}
            onSelect={onSelectRace}
          />
        )}
      </aside>

      <Separator orientation="vertical" />

      <main className="flex-1 overflow-y-auto p-6 flex flex-col gap-4">
        <div className="flex items-center gap-3">
          <h1 className="text-lg font-semibold">Referee View</h1>
          {selectedRace && <RaceStateChip status={selectedRace.status} />}
          <RaceClockDisplay clock={raceClock} readAt={raceClockReadAt} />
          {following ? (
            <span className="text-xs text-muted-foreground">
              {live ? 'Following the live race' : 'No race is live; showing the last one'}
            </span>
          ) : (
            <Button variant="link" size="sm" onClick={() => setPinnedRaceId(null)}>
              Follow the live race
            </Button>
          )}
          <div className="ml-auto flex gap-2">
            {reportDialog ? (
              <Button
                variant="outline"
                size="sm"
                onClick={() => { setReportEntryId(undefined); setReportOpen(true); }}
                disabled={!selectedRaceId}
              >
                Report a driver
              </Button>
            ) : (
              <>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => { setIncidentEntryId(undefined); setIncidentOpen(true); }}
                  disabled={!selectedRaceId}
                >
                  Raise Incident
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => { setPenaltyEntryId(undefined); setPenaltyOpen(true); }}
                  disabled={!selectedRaceId}
                >
                  Apply Penalty
                </Button>
              </>
            )}
          </div>
        </div>

        {!selectedRaceId ? (
          <p className="text-sm text-muted-foreground">Select a race from the run order.</p>
        ) : (
          <>
            <JumpStartAlert
              jumpStarts={jumpStarts}
              onPenalty={(entryId) => {
                if (reportDialog) { setReportEntryId(entryId); setReportOpen(true); return; }
                setPenaltyEntryId(entryId); setPenaltyOpen(true);
              }}
              onDismiss={onDismissJumpStart}
            />
            <WrongHeatAlert
              flags={wrongHeat}
              onApprove={(n) => onWrongHeatDecision('approve', n)}
              onDisapprove={(n) => onWrongHeatDecision('disapprove', n)}
              busy={mutations.approveWrongHeat.isPending || mutations.disapproveWrongHeat.isPending}
            />
            <BattlesPanel groups={battleGroups} />
            <LiveTimingPanel
              raceId={selectedRaceId}
              status={selectedRace?.status ?? 'PENDING'}
              highlightEntryIds={highlightEntryIds}
              jumpStartEntryIds={jumpStartEntryIds}
              rowActions={(row) => reportDialog ? (
                <div className="flex justify-end gap-1">
                  <Button
                    variant="outline"
                    size="sm"
                    aria-label={`Report ${row.driverName}`}
                    onClick={() => { setReportEntryId(row.entryId); setReportOpen(true); }}
                  >
                    Report
                  </Button>
                </div>
              ) : (
                <div className="flex justify-end gap-1">
                  <Button
                    variant="outline"
                    size="sm"
                    aria-label={`Raise an incident for ${row.driverName}`}
                    onClick={() => { setIncidentEntryId(row.entryId); setIncidentOpen(true); }}
                  >
                    Incident
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    aria-label={`Apply a penalty to ${row.driverName}`}
                    onClick={() => { setPenaltyEntryId(row.entryId); setPenaltyOpen(true); }}
                  >
                    Penalty
                  </Button>
                </div>
              )}
            />
            <RaceHistoryPanel raceId={selectedRaceId} status={selectedRace?.status ?? 'PENDING'} />
          </>
        )}
      </main>

      {reportDialog && selectedRaceId != null && (
        <ReportDialog
          open={reportOpen}
          onOpenChange={setReportOpen}
          raceId={selectedRaceId}
          eventId={eventId}
          drivers={drivers}
          defaultEntryId={reportEntryId}
          raceFinished={selectedRace?.status === 'FINISHED'}
        />
      )}
      <IncidentDialog
        open={incidentOpen}
        onOpenChange={setIncidentOpen}
        onSubmit={onIncident}
        isPending={mutations.incident.isPending}
        drivers={drivers}
        defaultEntryId={incidentEntryId}
      />
      <PenaltyDialog
        open={penaltyOpen}
        onOpenChange={setPenaltyOpen}
        onSubmit={onPenalty}
        isPending={mutations.penalty.isPending}
        drivers={drivers}
        defaultEntryId={penaltyEntryId}
        defaultReason={penaltyEntryId && jumpStartEntryIds.has(penaltyEntryId) ? 'Jump start' : undefined}
      />
    </div>
  );
}
