import { useState, useEffect, useMemo, useRef } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useHelpContent } from '@/context/HelpContext';
import { RaceControlHelp } from '@/help/RaceControlHelp';
import { useRunOrder } from '@/hooks/race-control/useRunOrder';
import { useVoiceSpeeds } from '@/hooks/race-control/useVoiceSpeeds';
import { useSilenceOnLeave } from '@/hooks/race-control/useSilenceOnLeave';
import { useRaceStateMutations } from '@/hooks/race-control/useRaceStateMutations';
import { useStomp } from '@/hooks/race-control/useStomp';
import { useLiveTiming } from '@/hooks/race-control/useLiveTiming';
import { useAudioAllowed } from '@/hooks/race-control/useAudioAllowed';
import { useRaceClock } from '@/hooks/race-control/useRaceClock';
import { useStartCountdown } from '@/hooks/race-control/useStartCountdown';
import { useAutoRun } from '@/hooks/race-control/useAutoRun';
import { useResultsHold } from '@/hooks/race-control/useResultsHold';
import { AutoRunPanel } from './panels/AutoRunPanel';
import { DayProgressBanner } from './panels/DayProgressBanner';
import { useDayProgress } from '@/hooks/race-control/useDayProgress';
import { useAnnouncements } from '@/hooks/race-control/useAnnouncements';
import { usePreRaceReadiness } from '@/hooks/race-control/usePreRaceReadiness';
import { usePregeneratedClips } from '@/hooks/race-control/usePregeneratedClips';
import { lapPace } from '@/hooks/race-control/raceAudioCues';
import { getAudioSettings } from '@/lib/audioApi';
import { RunOrderPanel, type RaceSpanPlace } from './panels/RunOrderPanel';
import { GridEditorPanel } from './panels/GridEditorPanel';
import { LiveTimingPanel } from './panels/LiveTimingPanel';
import { FeaturedDriverPanel } from './panels/FeaturedDriverPanel';
import { DriverVoicePanel } from './panels/DriverVoicePanel';
import { FinishedPanel } from './panels/FinishedPanel';
import { QualifyingTablePanel } from './panels/QualifyingTablePanel';
import { FinalsLineupPanel } from './panels/FinalsLineupPanel';
import { HeatLineupsPanel } from './panels/HeatLineupsPanel';
import { PlaceOutlookPanel } from './panels/PlaceOutlookPanel';
import { ScrutineeringHoldBanner } from './panels/ScrutineeringHoldBanner';
import { AudioSettingsPanel } from './panels/AudioSettingsPanel';
import { RaceClockDisplay } from './panels/RaceClockDisplay';
import {
  useSidebarLayout,
  SIDEBAR_MIN_WIDTH,
  SIDEBAR_MAX_WIDTH,
} from '@/hooks/race-control/useSidebarLayout';
import { PanelLeftClose, PanelLeftOpen } from 'lucide-react';
import { CockpitSectionsMenu } from '@/components/CockpitSectionsMenu';
import { useCockpitSections } from '@/hooks/race-control/useCockpitSections';
import { useAudioVolume } from '@/hooks/race-control/useAudioVolume';
import { WrongHeatAlert } from './panels/WrongHeatAlert';
import { useWrongHeat } from '@/hooks/race-control/useWrongHeat';
import { UnknownTransponderLinkDialog } from './dialogs/UnknownTransponderLinkDialog';
import { RunLaterDialog } from './dialogs/RunLaterDialog';
import { UnknownTransponderHintText } from './panels/TransponderHints';
import { RoundGeneratorWizard } from './RoundGeneratorWizard';
import { FinalsLineupScreen } from './FinalsLineupScreen';
import { Button } from '@/components/ui/button';
import { getFinalsReview, moveFinal, type RunOrderItemDto } from '@/lib/raceControlApi';
import { roundName } from '@/lib/format';
import { getApiErrorMessage } from '@/lib/errors';
import { useConfirm } from '@/components/ConfirmDialog';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { NextHeatBanner } from './panels/NextHeatBanner';
import { ReportDialog } from './dialogs/ReportDialog';
import { WalkInDrawer } from './dialogs/WalkInDrawer';
import { SwapTransponderDialog } from './dialogs/SwapTransponderDialog';
import { MoreMenu } from '@/components/MoreMenu';
import { RaceStateChip } from '@/components/RaceStateChip';
import { ClassSwatch } from '@/components/ClassSwatch';
import { useRoles } from '@/hooks/useRoles';
import { LinkedTransponderPanel } from './panels/LinkedTransponderPanel';
import { useIgnoredLapToast } from '@/hooks/race-control/useIgnoredLapToast';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';

/** Statuses of a race that has results worth reading. */
const RESULT_STATUSES: string[] = ['RUNNING', 'STOPPED', 'FINISHED'];

/** The heading for the selected race, led by the class colour when the club picked one. */
function RaceHeading({ item }: { item: RunOrderItemDto | undefined }) {
  return (
    <>
      <ClassSwatch colour={item?.classColour} className="mr-2" />
      {raceTitle(item)}
    </>
  );
}

function raceTitle(item: RunOrderItemDto | undefined) {
  if (!item) return 'No race selected';
  return `${roundName(item)} — ${item.className} — Heat ${item.heatNumber}`;
}

/** How the race will start, so the director can see whether the drivers will be called one by one. */
function describeStart(startType: string, staggerIntervalSeconds: number | undefined) {
  switch (startType) {
    case 'STAGGER': {
      const seconds = Math.max(staggerIntervalSeconds ?? 1, 1);
      return `Staggered start: the start horn, then each driver is called by name every ${seconds} ` +
        `${seconds === 1 ? 'second' : 'seconds'} in grid order.`;
    }
    case 'ROLLING':
      return 'Rolling start: the clock starts when the first car crosses the line. Drivers are not called one by one.';
    default:
      return 'Grid start: every car goes together on the start horn. Drivers are not called one by one.';
  }
}

/** A toast for a race command the server refused, with its reason (such as a race already running). */
function commandFailed(command: string) {
  return (err: unknown) =>
    toast.error(`${command} failed: ${getApiErrorMessage(err, 'try again, and check the connection if it keeps failing.')}`);
}

function CockpitView() {
  const { confirm, dialog: confirmDialog } = useConfirm();
  const autoRunAsk = useExperimentFlag('autoRunAsk');
  const [walkInOpen, setWalkInOpen] = useState(false);
  const [swapOpen, setSwapOpen] = useState(false);
  const [reportEntryId, setReportEntryId] = useState<number | null>(null);
  const { eventId: eventIdStr } = useParams<{ eventId: string }>();
  const eventId = Number(eventIdStr);
  const navigate = useNavigate();

  useHelpContent(RaceControlHelp);

  const autoRun = useAutoRun(eventId || null);
  const autoRunArmed = autoRun.state?.armed === true;
  const sections = useCockpitSections();
  const { data: dayProgress, isLoading: dayProgressLoading } = useDayProgress(eventId || null, autoRunArmed);
  // A planned event builds its run order from the day plan, so Generate and Regenerate open the planner's review
  // (#1030) instead of the flat wizard, which would replace the plan's structure with a different one
  const planned = dayProgress?.planned === true;
  const openGenerator = (regenerate: boolean) =>
    planned ? navigate(`/admin/events/${eventId}/planner?review=1`) : (regenerate ? setRegenerateOpen(true) : setGeneratorOpen(true));
  // Which day plan span each race belongs to, so the run order can group its heats under the span's name
  const spanOfRace = useMemo(() => {
    const map = new Map<number, RaceSpanPlace>();
    for (const span of dayProgress?.planned ? dayProgress.raceSpans : []) {
      for (const raceId of span.raceIds) map.set(raceId, { id: span.id, name: span.name, day: span.dayNumber });
    }
    return map;
  }, [dayProgress]);
  const { data: runOrder = [], isLoading, isError } = useRunOrder(eventId || null, autoRunArmed);
  const [selectedRaceId, setSelectedRaceId] = useState<number | null>(null);

  // While auto run is on the page follows the race it is on, so its announcements and clock are the ones heard
  const autoRunRaceId = autoRunArmed ? autoRun.state?.nextRaceId ?? null : null;
  // When the race on screen has just finished, the results stay up for the results hold before moving on
  const [holdSeconds] = useResultsHold();
  const [followedRaceId, setFollowedRaceId] = useState<number | null>(null);
  const [holdingResultsOf, setHoldingResultsOf] = useState<{ from: number; to: number } | null>(null);
  if (autoRunRaceId !== followedRaceId) {
    setFollowedRaceId(autoRunRaceId);
    if (autoRunRaceId === null) {
      // Auto run was switched off: stay where the director is
      setHoldingResultsOf(null);
    } else if (holdingResultsOf) {
      // The next race changed again during the hold (skipped or emptied): keep holding, for the new one
      setHoldingResultsOf({ from: holdingResultsOf.from, to: autoRunRaceId });
    } else {
      const previous = runOrder.find((r) => r.raceId === followedRaceId);
      const resultsOnScreen = holdSeconds > 0 && followedRaceId !== null && selectedRaceId === followedRaceId
        && previous !== undefined && RESULT_STATUSES.includes(previous.status);
      if (resultsOnScreen) {
        setHoldingResultsOf({ from: followedRaceId, to: autoRunRaceId });
      } else {
        setSelectedRaceId(autoRunRaceId);
      }
    }
  }
  // A restart of the held race puts it back to pending: nothing to hold on
  const heldFromStatus = holdingResultsOf ? runOrder.find((r) => r.raceId === holdingResultsOf.from)?.status : undefined;
  if (holdingResultsOf && heldFromStatus !== undefined && !RESULT_STATUSES.includes(heldFromStatus)) {
    setHoldingResultsOf(null);
  }
  // Moves on when the hold is up, or at once if the next race is already on the grid so its calls are heard
  const heldTargetStatus = holdingResultsOf
    ? runOrder.find((r) => r.raceId === holdingResultsOf.to)?.status
    : undefined;
  const moveOnNow = heldTargetStatus === 'GRID' || heldTargetStatus === 'RUNNING';
  useEffect(() => {
    if (!holdingResultsOf) return;
    const timer = setTimeout(() => {
      // Left alone if the director picked another race meanwhile
      setSelectedRaceId((current) => (current === holdingResultsOf.from ? holdingResultsOf.to : current));
      setHoldingResultsOf(null);
    }, moveOnNow ? 0 : holdSeconds * 1000);
    return () => clearTimeout(timer);
  }, [holdingResultsOf, holdSeconds, moveOnNow]);

  // Generating rounds and finishing races are race director commands; referees also see the cockpit
  const { canRunEvent: canControlRace, isOfficial } = useRoles();
  const [generatorOpen, setGeneratorOpen] = useState(false);
  const [regenerateOpen, setRegenerateOpen] = useState(false);
  const queryClient = useQueryClient();
  const onMoveFinal = (raceId: number, direction: 'UP' | 'DOWN') =>
    moveFinal(raceId, direction)
      .then(() => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.runOrder(eventId) }))
      .catch(commandFailed('Moving the final'));

  // Unknown transponder link dialog state
  const [linkDialogOpen, setLinkDialogOpen] = useState(false);
  const [linkTransponderNumber, setLinkTransponderNumber] = useState<string>('');
  // The car a transponder was just linked to: its live row flashes for a moment (#1035)
  const [linkedFlash, setLinkedFlash] = useState<{ entryId: number; n: number } | null>(null);
  const linkedFlashTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(linkedFlashTimer.current), []);
  // Unknown transponders seen in the selected race
  const [unknown, setUnknown] = useState<{
    raceId: number | null;
    numbers: string[];
    seen: Record<string, UnknownSighting>;
  }>({
    raceId: null,
    numbers: [],
    seen: {},
  });

  // Auto-select first non-FINISHED race on load (adjusting state while rendering rather than in an effect)
  if (runOrder.length > 0 && selectedRaceId === null) {
    const active = runOrder.find((r) => r.status !== 'FINISHED') ?? runOrder[0];
    setSelectedRaceId(active.raceId);
  }

  const selectedRace = runOrder.find((r) => r.raceId === selectedRaceId);
  // The race after a finished one that is still waiting: offered by the next heat button
  const nextItem =
    selectedRace?.status === 'FINISHED'
      ? runOrder.slice(runOrder.findIndex((r) => r.raceId === selectedRaceId) + 1).find((r) => r.status === 'PENDING')
      : undefined;

  // Live timing rows (for AUDIO-04 beep detection)
  const { rows: liveRows } = useLiveTiming(selectedRaceId);

  const [volumePercent] = useAudioVolume();
  const sidebar = useSidebarLayout();
  const audio = useAudioAllowed();

  // Fetch audio settings — shared query key with AudioSettingsPanel so only one request fires
  const { data: audioSettings } = useQuery({
    queryKey: raceControlQueryKeys.audioSettings(),
    queryFn: () => getAudioSettings(),
  });

  // How the race starts, shown under the race title while it is on the grid or running
  const { data: preRaceReadiness } = usePreRaceReadiness(
    selectedRace?.status === 'GRID' || selectedRace?.status === 'RUNNING' ? selectedRaceId : null,
  );

  // The race clock shows the time left
  const { clock: raceClock, readAt: raceClockReadAt } = useRaceClock(selectedRaceId, selectedRace?.status);

  // Audio announcements (AUDIO-02, AUDIO-03, AUDIO-04, AUDIO-05, AUDIO-06, AUDIO-11)
  // Auto run's lead-in cue arrives through the announcements, but the count itself is below
  const leadInRef = useRef<(seconds: number) => void>(() => undefined);
  useVoiceSpeeds(audioSettings);
  useSilenceOnLeave();
  const { playBeep, setClipMap, recentCalls } = useAnnouncements({
    raceId: selectedRaceId,
    onStartCountdown: (seconds) => leadInRef.current(seconds),
    settings: audioSettings ?? null,
    volume: volumePercent / 100,
  });

  // Fetch and cache pre-generated clips when race enters GRID (AUDIO-10)
  usePregeneratedClips({
    raceId: selectedRaceId,
    raceState: selectedRace?.status,
    setClipMap,
    settingsKey: audioSettings
      ? JSON.stringify([audioSettings.countdownIntervals, audioSettings.wording, audioSettings.announceCarFinish])
      : undefined,
  });

  // Track previous last-lap timestamps to detect new laps (AUDIO-04 beep wiring)
  const prevPassingRef = useRef<Map<number, number>>(new Map());
  // Each driver's best lap before the latest passing, to tell whether a lap improved on it
  const prevBestRef = useRef<Map<number, number>>(new Map());
  useEffect(() => {
    if (selectedRace?.status !== 'RUNNING') return;
    const prev = prevPassingRef.current;
    const prevBest = prevBestRef.current;
    liveRows.forEach((row) => {
      const prevTime = prev.get(row.entryId);
      if (
        row.lastPassingTimeMs &&
        row.lastPassingTimeMs !== prevTime
      ) {
        playBeep(lapPace(prevBest.get(row.entryId), row));
      }
      if (row.lastPassingTimeMs) {
        prev.set(row.entryId, row.lastPassingTimeMs);
      }
      if (row.bestLapMs !== null) {
        prevBest.set(row.entryId, row.bestLapMs);
      }
    });
  }, [liveRows, playBeep, selectedRace?.status]);

  // Subscribe to unknown transponder events when a race is running
  const unknownTopic =
    selectedRace?.status === 'RUNNING'
      ? `/topic/race/${selectedRace.raceId}/unknown-transponder`
      : null;
  const { data: unknownTransponderEvent } = useStomp<{ transponderNumber: string; passings?: number; seenAtMs?: number }>(
    unknownTopic,
  );

  useIgnoredLapToast(
    selectedRace?.status === 'RUNNING' ? `/topic/race/${selectedRace.raceId}/ignored-lap` : null,
  );

  // Clear unknown transponders when the race changes, then add each new one reported. Both adjust state while
  // rendering rather than in an effect.
  if (unknown.raceId !== selectedRaceId) {
    setUnknown({ raceId: selectedRaceId, numbers: [], seen: {} });
  }
  const [seenUnknownEvent, setSeenUnknownEvent] = useState(unknownTransponderEvent);
  if (unknownTransponderEvent !== seenUnknownEvent) {
    setSeenUnknownEvent(unknownTransponderEvent);
    const number = unknownTransponderEvent?.transponderNumber;
    if (number) {
      // Every crossing of an unknown number arrives (#1035): the box flashes; boxes keep their order so a Link button never moves under the cursor
      setUnknown((prev) => ({
        ...prev,
        numbers: prev.numbers.includes(number) ? prev.numbers : [...prev.numbers, number],
        seen: {
          ...prev.seen,
          [number]: {
            passings: unknownTransponderEvent.passings ?? (prev.seen[number]?.passings ?? 0) + 1,
            seenAtMs: unknownTransponderEvent.seenAtMs ?? 0,
            flash: (prev.seen[number]?.flash ?? 0) + 1,
          },
        },
      }));
    }
  }
  const unknownTransponders = unknown.raceId === selectedRaceId ? unknown.numbers : [];

  // Subscribe to the bump-up alert for any selected final. The server sends it once, as a B/C-final finishes and
  // promotes drivers to the next final, so the subscription must already be open before the race finishes.
  const bumpUpTopic =
    selectedRace?.roundType === 'FINAL' ? `/topic/race/${selectedRace.raceId}/bump-up-alert` : null;
  const { data: bumpUpAlert } = useStomp<{ finishedRaceId: number; promotedEntryIds: number[] }>(bumpUpTopic);

  // useStomp hands back the last frame again when a final is reselected, so toast each finished race only once
  const toastedBumpUps = useRef(new Set<number>());
  useEffect(() => {
    if (bumpUpAlert && !toastedBumpUps.current.has(bumpUpAlert.finishedRaceId)) {
      toastedBumpUps.current.add(bumpUpAlert.finishedRaceId);
      toast.success(
        `Bump-up applied — ${bumpUpAlert.promotedEntryIds.length} driver(s) promoted to next final. Check the grid before starting.`,
        { duration: 8000 },
      );
    }
  }, [bumpUpAlert]);

  const mutations = useRaceStateMutations(selectedRaceId ?? 0, eventId);

  // Drivers seen in a heat they are not in; the passings do not count until an official approves
  const wrongHeat = useWrongHeat(selectedRaceId);
  function decideWrongHeat(decision: 'approve' | 'disapprove', transponderNumber: string) {
    const mutation = decision === 'approve' ? mutations.approveWrongHeat : mutations.disapproveWrongHeat;
    mutation.mutate(transponderNumber, {
      onSuccess: () => toast.success(decision === 'approve'
        ? 'Driver added to this race and their laps counted'
        : 'Driver kept out of this race'),
      onError: (e) => toast.error(getApiErrorMessage(e, 'The decision could not be saved. Try again.')),
    });
  }

  // Disapprove all: every request is sent, and the outcome is one toast (mutate's per-call callbacks only fire for the
  // last call, so a failure on an earlier driver would go unseen)
  async function disapproveAllWrongHeat(transponderNumbers: string[]) {
    const results = await Promise.allSettled(transponderNumbers.map((n) => mutations.disapproveWrongHeat.mutateAsync(n)));
    const failed = results.filter((r) => r.status === 'rejected').length;
    if (failed === 0) toast.success(`${transponderNumbers.length} drivers kept out of this race`);
    else toast.error(`${failed} of ${transponderNumbers.length} decisions could not be saved. Try again.`);
  }

  function handleLinkTransponder(transponderNumber: string) {
    setLinkTransponderNumber(transponderNumber);
    setLinkDialogOpen(true);
  }

  function handleLinked(_lapsCredited: number, entryId: number) {
    // A new count each time, so linking the same car again restarts its flash
    setLinkedFlash((prev) => ({ entryId, n: (prev?.n ?? 0) + 1 }));
    window.clearTimeout(linkedFlashTimer.current);
    linkedFlashTimer.current = window.setTimeout(() => setLinkedFlash(null), 2500);
    setUnknown((prev) => ({ ...prev, numbers: prev.numbers.filter((t) => t !== linkTransponderNumber) }));
    setLinkTransponderNumber('');
  }

  // A final can't be called or started until every qualifying heat for its class is finished
  const unfinishedQualifiers =
    selectedRace?.roundType === 'FINAL'
      ? runOrder.filter(
          (r) =>
            r.roundType === 'QUALIFIER' &&
            r.eventClassId === selectedRace.eventClassId &&
            r.status !== 'FINISHED',
        ).length
      : 0;
  const finalBlocked = unfinishedQualifiers > 0;
  // The race after a finished one is a final whose class still has a qualifying heat to run: its grid cannot be called
  const nextBlocked = nextItem?.roundType === 'FINAL'
    && runOrder.some((r) => r.roundType === 'QUALIFIER' && r.eventClassId === nextItem.eventClassId && r.status !== 'FINISHED');

  function onCallGrid() {
    mutations.callGrid.mutate(undefined, {
      onError: commandFailed('Call grid'),
    });
  }

  function onStart() {
    mutations.start.mutate(undefined, {
      onError: commandFailed('Start'),
    });
  }

  // From the grid, Start first runs the club's lead-in (if it has one), then starts the race
  const startCountdown = useStartCountdown({
    seconds: audioSettings?.startCountdownSeconds ?? 10,
    volume: volumePercent / 100,
    onDone: onStart,
    settings: audioSettings,
    watch: `${selectedRaceId}:${selectedRace?.status}`,
  });

  useEffect(() => {
    leadInRef.current = startCountdown.leadIn;
  }, [startCountdown.leadIn]);

  function onStop() {
    mutations.stop.mutate(undefined, {
      onError: commandFailed('Stop'),
    });
  }

  async function onFinish() {
    // When every car has taken the flag the race is already ending itself, so there is nothing to ask
    const allHaveFlag = liveRows.length > 0 && liveRows.every((r) => r.finished === true);
    const behind = liveRows.filter((r) => r.finished !== true).length;
    if (!allHaveFlag) {
      const confirmed = await confirm({
        title: 'Finish this race?',
        description: behind > 0
          ? `${behind} ${behind === 1 ? 'car has' : 'cars have'} not taken the flag. Its result is saved and the next race can be called.`
          : 'Its result is saved and the next race can be called.',
        confirmLabel: 'Finish',
      });
      if (!confirmed) return;
    }
    mutations.finish.mutate(undefined, {
      onError: commandFailed('Finish'),
    });
  }

  // Next heat button: "Open and call grid" on the race after a finished one. Selecting it re-binds the race
  // commands to that race, so the grid is called once the selection has settled.
  const callGridFor = useRef<number | null>(null);
  const selectedStatus = selectedRace?.status;
  useEffect(() => {
    const wanted = callGridFor.current;
    if (wanted === null) return;
    if (selectedRaceId !== wanted) {
      // The selection moved elsewhere (auto run, or the director picked another race): forget the request
      callGridFor.current = null;
    } else if (selectedStatus === 'PENDING') {
      callGridFor.current = null;
      if (!finalBlocked) onCallGrid();
    }
    // onCallGrid reads the mutations bound to the selected race, so it is current whenever the selection is
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedRaceId, selectedStatus]);
  function openNextAndCallGrid() {
    if (!nextItem || nextBlocked) return;
    callGridFor.current = nextItem.raceId;
    setSelectedRaceId(nextItem.raceId);
  }

  // Space does what the big button says, N opens the next heat, S stops. Ignored while typing, in a dialog, or on a
  // focused button or link (they have their own Space).
  const lastSpaceAt = useRef(0);
  const keyActionRef = useRef<(key: string) => boolean>(() => false);
  const keyAction = (key: string) => {
    if (!canControlRace || !selectedRace) return false;
    const status = selectedRace.status;
    // Another race is on the grid or track: Space and N never act on a waiting race meanwhile
    const otherActive = runOrder.some((r) => r.raceId !== selectedRace.raceId && ['GRID', 'RUNNING', 'STOPPED'].includes(r.status));
    if (key === ' ') {
      // One Space per 1.5 seconds, so a quick double tap cannot chain finish, call grid and start
      const now = Date.now();
      if (now - lastSpaceAt.current < 1500) return true;
      if ((status === 'PENDING' || status === 'FINISHED') && otherActive) return false;
      lastSpaceAt.current = now;
      if (status === 'PENDING' && !finalBlocked && !mutations.callGrid.isPending) onCallGrid();
      else if (status === 'GRID' && startCountdown.remaining == null && !finalBlocked && !mutations.start.isPending) startCountdown.begin();
      else if (status === 'RUNNING' && !mutations.finish.isPending) void onFinish();
      else if (status === 'STOPPED' && !mutations.start.isPending) onStart();
      else if (status === 'FINISHED' && nextItem && !nextBlocked) openNextAndCallGrid();
      else return false;
      return true;
    }
    if (key === 'n') {
      if (otherActive) return false;
      const next = runOrder.slice(runOrder.findIndex((r) => r.raceId === selectedRace.raceId) + 1).find((r) => r.status === 'PENDING')
        ?? runOrder.find((r) => r.status === 'PENDING');
      if (!next) return false;
      setSelectedRaceId(next.raceId);
      return true;
    }
    if (key === 's' && status === 'RUNNING' && !mutations.stop.isPending) {
      onStop();
      return true;
    }
    return false;
  };
  useEffect(() => { keyActionRef.current = keyAction; });
  useEffect(() => {
    function onKeyDown(e: KeyboardEvent) {
      if (e.ctrlKey || e.metaKey || e.altKey || e.repeat) return;
      const target = e.target as HTMLElement | null;
      if (target?.closest('input, textarea, select, button, a, [contenteditable="true"], [role="dialog"], [role="alertdialog"]')) return;
      if (document.querySelector('[role="dialog"], [role="alertdialog"]')) return;
      if (keyActionRef.current(e.key.toLowerCase())) e.preventDefault();
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  async function onAbandon() {
    const confirmed = await confirm({
      title: `Abandon ${raceTitle(selectedRace)}?`,
      description: 'The race ends now and its result is saved as it stands.',
      confirmLabel: 'Abandon',
      destructive: true,
    });
    if (!confirmed) return;
    mutations.abandon.mutate(undefined, { onError: commandFailed('Abandon') });
  }

  async function onRestart() {
    const confirmed = await confirm({
      title: `Restart ${raceTitle(selectedRace)} from scratch?`,
      description: 'Its timing, any saved result, and the marshal laps and penalties given in it will be cleared. A copy is kept in the audit log.',
      confirmLabel: 'Restart',
      destructive: true,
    });
    if (!confirmed) return;
    mutations.restart.mutate(undefined, {
      onError: commandFailed('Restart'),
    });
  }

  // Running the selected race later, from the pending panel or from the More menu after a restart is needed (#838)
  const [runLaterOpen, setRunLaterOpen] = useState(false);

  function onRunLater(afterRaceId: number) {
    const restartFirst = selectedRace?.status !== 'PENDING';
    mutations.runLater.mutate({ afterRaceId, restartFirst }, {
      onSuccess: () => {
        setRunLaterOpen(false);
        toast.success(restartFirst ? 'Race restarted and moved later in the run order.' : 'Race moved later in the run order.');
      },
      onError: commandFailed('Moving the race later'),
    });
  }

  /** The wrong-heat alert, listed straight under the live results while a race is running or stopped. */
  const wrongHeatAlert = (
    <WrongHeatAlert
      flags={wrongHeat}
      onApprove={(n) => decideWrongHeat('approve', n)}
      onDisapprove={(n) => decideWrongHeat('disapprove', n)}
      busy={mutations.approveWrongHeat.isPending || mutations.disapproveWrongHeat.isPending}
      onDisapproveAll={disapproveAllWrongHeat}
    />
  );
  /** Restart and Abandon live behind a More button (#769), away from Stop and Finish; each still asks to confirm. */
  const moreMenu = (
    <MoreMenu>
      {(close) => (
        <>
          <Button
            variant="outline"
            onClick={() => { close(); void onRestart(); }}
            disabled={mutations.restart.isPending}
          >
            Restart
          </Button>
          {canControlRace && selectedRace?.status !== 'PENDING' && (
            <Button
              variant="outline"
              onClick={() => { close(); setRunLaterOpen(true); }}
              disabled={mutations.runLater.isPending}
              title="Restart the race from scratch and run it after a later race, such as after the decoder restarted"
            >
              Restart and run later
            </Button>
          )}
          <Button
            variant="destructive"
            onClick={() => { close(); void onAbandon(); }}
            disabled={mutations.abandon.isPending}
          >
            Abandon
          </Button>
        </>
      )}
    </MoreMenu>
  );

  function renderMainPanel() {
    if (isError) {
      return (
        <div className="flex items-center justify-center h-48 text-destructive text-sm">
          Could not load the run order. Check the connection to the timing laptop and try again.
        </div>
      );
    }

    if (!isLoading && runOrder.length === 0) {
      return (
        <div className="flex flex-col gap-4">
          <h2 className="text-lg font-semibold">No races yet</h2>
          <p className="text-sm text-muted-foreground">
            {canControlRace
              ? 'Generate the practice, qualifying and finals rounds for this event to build its run order.'
              : 'A race director or admin needs to generate the rounds for this event first.'}
          </p>
          {canControlRace && (
            <Button onClick={() => openGenerator(false)} disabled={dayProgressLoading} className="w-fit">
              {planned ? 'Generate from the plan' : 'Generate Rounds'}
            </Button>
          )}
        </div>
      );
    }

    if (!selectedRace || isLoading) {
      return (
        <div className="flex items-center justify-center h-48 text-muted-foreground text-sm">
          {isLoading ? 'Loading run order…' : 'Select a race from the list.'}
        </div>
      );
    }

    switch (selectedRace.status) {
      case 'PENDING':
        return (
          <div className="flex flex-col gap-4">
            <div className="flex flex-wrap items-center gap-3">
              <h2 className="text-lg font-semibold"><RaceHeading item={selectedRace} /></h2>
              <RaceStateChip status={selectedRace.status} />
            </div>
            <p className="text-sm text-muted-foreground">Race is pending. Call the grid when ready.</p>
            <Button
              onClick={onCallGrid}
              disabled={mutations.callGrid.isPending || finalBlocked}
              className="w-fit pointer-coarse:min-h-11"
            >
              {mutations.callGrid.isPending ? 'Calling grid…' : 'Call Grid'}
            </Button>
            {canControlRace && (
              <Button
                variant="outline"
                onClick={() => setRunLaterOpen(true)}
                className="w-fit"
                title="Give the drivers time to recharge by running this heat after a later race"
              >
                Run later…
              </Button>
            )}
            {canControlRace && (
              <Button
                variant="outline"
                onClick={onAbandon}
                disabled={mutations.abandon.isPending}
                className="w-fit"
                title="For a heat that will never run, such as one with no one in it"
              >
                Abandon heat
              </Button>
            )}
            {finalBlocked && (
              <p className="text-sm text-destructive">
                {unfinishedQualifiers} qualifying {unfinishedQualifiers === 1 ? 'heat' : 'heats'} for{' '}
                {selectedRace.className} still to finish before this final can run.
              </p>
            )}
            {sections.isShown('lineups') && selectedRace.roundType === 'FINAL' && (
              <>
                <FinalsLineupPanel
                  key={selectedRace.eventClassId}
                  eventId={eventId}
                  eventClassId={selectedRace.eventClassId}
                  canEdit={canControlRace}
                />
                <QualifyingTablePanel eventId={eventId} eventClassId={selectedRace.eventClassId} />
              </>
            )}
            {sections.isShown('lineups') && selectedRace.roundType !== 'FINAL' && (
              <HeatLineupsPanel
                race={selectedRace}
                runOrder={runOrder}
                onSelect={setSelectedRaceId}
                canMove={canControlRace}
              />
            )}
            {sections.isShown('lineups') && selectedRace.roundType === 'QUALIFIER' && (
              <PlaceOutlookPanel eventClassId={selectedRace.eventClassId} />
            )}
          </div>
        );

      case 'GRID':
        return (
          <div className="flex flex-col gap-3">
            {preRaceReadiness?.startType && (
              <p className="text-sm text-muted-foreground" data-testid="start-type-note">
                {describeStart(preRaceReadiness.startType, preRaceReadiness.staggerIntervalSeconds)}
              </p>
            )}
            <ScrutineeringHoldBanner raceId={selectedRace.raceId} />
            <GridEditorPanel
              raceId={selectedRace.raceId}
              onStart={startCountdown.begin}
              isStarting={mutations.start.isPending || startCountdown.remaining != null || finalBlocked}
            />
            {finalBlocked && (
              <p className="text-sm text-destructive">
                {unfinishedQualifiers} qualifying {unfinishedQualifiers === 1 ? 'heat' : 'heats'} for{' '}
                {selectedRace.className} still to finish before this final can start.
              </p>
            )}
            {startCountdown.remaining != null && (
              <div className="flex items-center gap-3" role="status">
                <span className="text-lg font-semibold">Starting in {startCountdown.remaining}…</span>
                <Button variant="outline" size="sm" onClick={startCountdown.cancel}>
                  Cancel
                </Button>
              </div>
            )}
          </div>
        );

      case 'RUNNING':
        return (
          <div className="flex flex-col gap-4">
            <div className="flex flex-wrap items-center gap-3">
              <h2 className="text-lg font-semibold"><RaceHeading item={selectedRace} /></h2>
              <RaceStateChip status={selectedRace.status} />
              <RaceClockDisplay clock={raceClock} readAt={raceClockReadAt} />
              <div className="flex gap-2 ml-auto">
                {canControlRace && (
                  <Button className="pointer-coarse:min-h-11" onClick={onFinish} disabled={mutations.finish.isPending}>
                    {mutations.finish.isPending ? 'Finishing…' : 'Finish Race'}
                  </Button>
                )}
                <Button className="pointer-coarse:min-h-11" variant="outline" onClick={onStop} disabled={mutations.stop.isPending}>
                  {mutations.stop.isPending ? 'Stopping…' : 'Stop'}
                </Button>
                {canControlRace && (
                  <Button className="pointer-coarse:min-h-11" variant="outline" asChild>
                    <Link to={`/race-control/event/${eventId}/hand-count/${selectedRace.raceId}`} target="_blank">
                      Hand count
                    </Link>
                  </Button>
                )}
                {moreMenu}
              </div>
            </div>
            {sections.isShown('liveTiming') && (
              <LiveTimingPanel
                raceId={selectedRace.raceId}
                status={selectedRace.status}
                showArrows={selectedRace.finalLetter !== null}
                flashEntryId={linkedFlash?.entryId ?? null}
                flashKey={linkedFlash?.n}
                rowActions={canControlRace ? (row) => (
                  <Button
                    variant="outline"
                    size="sm"
                    aria-label={`Report ${row.driverName}`}
                    onClick={() => setReportEntryId(row.entryId)}
                  >
                    Report
                  </Button>
                ) : undefined}
              />
            )}
            {wrongHeatAlert}
            {sections.isShown('liveTiming') && <FeaturedDriverPanel key={selectedRace.raceId} raceId={selectedRace.raceId} />}
            <DriverVoicePanel key={`voice-${selectedRace.raceId}`} raceId={selectedRace.raceId} />
            {canControlRace && <LinkedTransponderPanel raceId={selectedRace.raceId} />}
            {unknownTransponders.length > 0 && (
              <div className="mt-2 space-y-2">
                <p className="text-sm font-medium text-muted-foreground">Unknown Transponders</p>
                <div className="flex flex-wrap gap-2">
                  {unknownTransponders.map((t) => (
                    <div
                      key={t}
                      className="relative flex items-center gap-2 px-3 py-1.5 pointer-coarse:py-3 rounded-md bg-destructive/10 border border-destructive/20"
                    >
                      {unknown.seen[t] && (
                        <span
                          key={unknown.seen[t].flash}
                          aria-hidden="true"
                          className="unknown-flash pointer-events-none absolute inset-0 rounded-md bg-destructive/50 ring-2 ring-destructive"
                        />
                      )}
                      <span className="font-mono text-sm">{t}</span>
                      {unknown.seen[t] && (
                        <span className="text-xs text-muted-foreground">
                          seen {unknown.seen[t].passings} {unknown.seen[t].passings === 1 ? 'time' : 'times'}
                          {unknown.seen[t].seenAtMs > 0 && `, last ${new Date(unknown.seen[t].seenAtMs).toLocaleTimeString()}`}
                        </span>
                      )}
                      <UnknownTransponderHintText raceId={selectedRace.raceId} transponderNumber={t} />
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-6 px-2 text-xs"
                        onClick={() => handleLinkTransponder(t)}
                      >
                        Link to entry
                      </Button>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        );

      case 'STOPPED':
        return (
          <div className="flex flex-col gap-4">
            <div className="flex flex-wrap items-center gap-3">
              <h2 className="text-lg font-semibold"><RaceHeading item={selectedRace} /></h2>
              <RaceStateChip status={selectedRace.status} />
              <RaceClockDisplay clock={raceClock} readAt={raceClockReadAt} />
              <div className="flex gap-2 ml-auto">
                <Button className="pointer-coarse:min-h-11" onClick={onStart} disabled={mutations.start.isPending}>
                  {mutations.start.isPending ? 'Resuming…' : 'Resume Race'}
                </Button>
                {canControlRace && (
                  <Button variant="outline" onClick={onFinish} disabled={mutations.finish.isPending}>
                    {mutations.finish.isPending ? 'Finishing…' : 'Finish Race'}
                  </Button>
                )}
                {moreMenu}
              </div>
            </div>
            {sections.isShown('liveTiming') && (
              <LiveTimingPanel
                raceId={selectedRace.raceId}
                status={selectedRace.status}
                showArrows={selectedRace.finalLetter !== null}
                flashEntryId={linkedFlash?.entryId ?? null}
                flashKey={linkedFlash?.n}
                rowActions={canControlRace ? (row) => (
                  <Button
                    variant="outline"
                    size="sm"
                    aria-label={`Report ${row.driverName}`}
                    onClick={() => setReportEntryId(row.entryId)}
                  >
                    Report
                  </Button>
                ) : undefined}
              />
            )}
            {wrongHeatAlert}
            {sections.isShown('liveTiming') && <FeaturedDriverPanel key={selectedRace.raceId} raceId={selectedRace.raceId} />}
            <DriverVoicePanel key={`voice-${selectedRace.raceId}`} raceId={selectedRace.raceId} />
          </div>
        );

      case 'FINISHED':
        return (
          <div className="flex flex-col gap-4">
            {canControlRace && (
              <NextHeatBanner
                next={nextItem ?? null}
                blocked={nextBlocked}
                title={raceTitle(nextItem)}
                onOpen={openNextAndCallGrid}
                busy={mutations.callGrid.isPending}
              />
            )}
            <FinishedPanel raceId={selectedRace.raceId} eventId={eventId} onRestart={onRestart} isRestarting={mutations.restart.isPending} />
          </div>
        );
    }
  }

  const activeRace = runOrder.find(
    (r) => r.status === 'GRID' || r.status === 'RUNNING' || r.status === 'STOPPED',
  );

  return (
    <div className="flex h-full gap-0">
      {sidebar.collapsed ? (
        <div className="shrink-0 border-r px-1 py-2">
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label="Show run order"
            title="Show run order"
            onClick={sidebar.toggleCollapsed}
          >
            <PanelLeftOpen className="h-4 w-4" />
          </Button>
        </div>
      ) : (
      <>
      <aside className="shrink-0 overflow-y-auto" style={{ width: sidebar.width }}>
        <div className="flex items-center justify-between px-4 py-3 border-b">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
            Run Order
          </p>
          <div className="flex items-center">
            <CockpitSectionsMenu isShown={sections.isShown} onToggle={sections.toggle} hiddenCount={sections.hiddenCount} />
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label="Hide run order"
              title="Hide run order"
              onClick={sidebar.toggleCollapsed}
            >
              <PanelLeftClose className="h-4 w-4" />
            </Button>
          </div>
        </div>
        <DayProgressBanner eventId={eventId} autoRunning={autoRunArmed} canControl={canControlRace} />
        {sections.isShown('autoRun') && (
          <AutoRunPanel
            autoRun={autoRun}
            canControl={canControlRace}
            showChip={autoRunAsk}
            offerRun={autoRunAsk && !autoRunArmed && activeRace?.status === 'RUNNING'}
          />
        )}
        {isLoading ? (
          <div className="p-4 space-y-2">
            {[...Array(6)].map((_, i) => (
              <div key={i} className="h-8 bg-muted animate-pulse rounded" />
            ))}
          </div>
        ) : (
          <RunOrderPanel
            items={runOrder}
            selectedRaceId={selectedRaceId}
            onSelect={setSelectedRaceId}
            onMoveFinal={canControlRace ? onMoveFinal : undefined}
            spanOfRace={spanOfRace}
          />
        )}

        {canControlRace && !isLoading && runOrder.length > 0 && runOrder.every((r) => r.status === 'PENDING') && (
          <div className="px-3 pb-3">
            <Button size="sm" variant="outline" className="w-full text-xs" disabled={dayProgressLoading} onClick={() => openGenerator(true)}>
              {planned ? 'Regenerate from plan' : 'Regenerate rounds'}
            </Button>
          </div>
        )}

        {(canControlRace || isOfficial) && (
          <div className="flex gap-2 px-3 pb-3">
            {canControlRace && (
              <Button size="sm" variant="outline" className="flex-1 text-xs" onClick={() => setWalkInOpen(true)}>
                Add walk-in
              </Button>
            )}
            {isOfficial && (
              <Button size="sm" variant="outline" className="flex-1 text-xs" onClick={() => setSwapOpen(true)}>
                Swap transponder
              </Button>
            )}
          </div>
        )}

        {/* Skip-to button: shown when user selects a PENDING race different from the active race */}
        {selectedRace?.status === 'PENDING' &&
          activeRace &&
          activeRace.raceId !== selectedRace.raceId && (
            <div className="px-3 pb-3">
              <Button
                size="sm"
                variant="outline"
                className="w-full text-xs"
                onClick={() =>
                  mutations.skipTo.mutate(
                    {
                      sourceRaceId: activeRace.raceId,
                      targetRaceId: selectedRace.raceId,
                    },
                    { onError: commandFailed('Jump to race') },
                  )
                }
                disabled={mutations.skipTo.isPending}
              >
                {mutations.skipTo.isPending ? 'Jumping…' : 'Jump to this race'}
              </Button>
            </div>
          )}

        {audio.blocked && (
          <div
            role="status"
            className="m-3 rounded border border-warning/50 bg-warning/10 p-3 text-xs"
          >
            <p>This browser is blocking sound until you click on the page.</p>
            <Button size="sm" variant="outline" className="mt-2 w-full text-xs" onClick={audio.unlock}>
              Enable sound
            </Button>
          </div>
        )}

        {sections.isShown('audio') && <AudioSettingsPanel recentCalls={recentCalls} />}
      </aside>

      <div
        role="separator"
        aria-orientation="vertical"
        aria-label="Resize run order"
        aria-valuenow={sidebar.width}
        aria-valuemin={SIDEBAR_MIN_WIDTH}
        aria-valuemax={SIDEBAR_MAX_WIDTH}
        tabIndex={0}
        title="Drag to resize, double-click to reset"
        className={`w-1.5 shrink-0 cursor-col-resize border-r touch-none hover:bg-primary/30 focus-visible:bg-primary/30 focus-visible:outline-none ${
          sidebar.dragging ? 'bg-primary/40' : ''
        }`}
        onPointerDown={sidebar.startDrag}
        onKeyDown={sidebar.onHandleKeyDown}
        onDoubleClick={sidebar.resetWidth}
      />
      </>
      )}

      <main className="flex-1 overflow-y-auto p-6 short:p-3">
        {renderMainPanel()}
      </main>

      <RoundGeneratorWizard open={generatorOpen} onOpenChange={setGeneratorOpen} eventId={eventId} />
      <RoundGeneratorWizard open={regenerateOpen} onOpenChange={setRegenerateOpen} eventId={eventId} regenerate />

      <UnknownTransponderLinkDialog
        transponderNumber={linkTransponderNumber}
        raceId={selectedRace?.raceId ?? 0}
        open={linkDialogOpen}
        onOpenChange={setLinkDialogOpen}
        onLinked={handleLinked}
        crossedEntryIds={liveRows.filter((row) => row.lastPassingTimeMs).map((row) => row.entryId)}
      />
      {canControlRace && selectedRace && (
        <ReportDialog
          key={selectedRace.raceId}
          open={reportEntryId !== null}
          onOpenChange={(open) => { if (!open) setReportEntryId(null); }}
          raceId={selectedRace.raceId}
          eventId={eventId}
          drivers={liveRows.map((r) => ({ entryId: r.entryId, driverName: r.driverName, carNumber: r.carNumber }))}
          defaultEntryId={reportEntryId ?? undefined}
        />
      )}
      {canControlRace && (
        <WalkInDrawer eventId={eventId} open={walkInOpen} onOpenChange={setWalkInOpen} />
      )}
      {isOfficial && (
        <SwapTransponderDialog eventId={eventId} open={swapOpen} onOpenChange={setSwapOpen} />
      )}
      {confirmDialog}
      {selectedRace && (
        <RunLaterDialog
          race={selectedRace}
          runOrder={runOrder}
          restartFirst={selectedRace.status !== 'PENDING'}
          open={runLaterOpen}
          busy={mutations.runLater.isPending}
          onOpenChange={setRunLaterOpen}
          onConfirm={onRunLater}
        />
      )}
    </div>
  );
}

/** What race control has seen of an unknown transponder number: crossings, when last, and a counter that restarts its flash. */
interface UnknownSighting {
  passings: number;
  seenAtMs: number;
  flash: number;
}

/**
 * The cockpit, except between the end of qualifying and the confirmed finals line-up: then race directors see the
 * dedicated line-up screen instead, so the finals are set before Call Grid is on offer. Referees keep the cockpit,
 * and a failed check shows the cockpit rather than lock anyone out of it.
 */
export default function CockpitPage() {
  const { eventId: eventIdStr } = useParams<{ eventId: string }>();
  const eventId = Number(eventIdStr);
  const { canRunEvent } = useRoles();
  const { data: review } = useQuery({
    queryKey: raceControlQueryKeys.finalsReview(eventId),
    queryFn: () => getFinalsReview(eventId),
    enabled: canRunEvent && eventId > 0,
    // Qualifying ends on a screen that is already open, so look again every few seconds until the line-up is set
    refetchInterval: (query) => (query.state.data?.confirmedAt ? false : 5000),
  });
  if (canRunEvent && review?.required) return <FinalsLineupScreen eventId={eventId} />;
  return <CockpitView />;
}
