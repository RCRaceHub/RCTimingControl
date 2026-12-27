import { useState } from 'react';
import { useSilenceOnLeave } from '@/hooks/race-control/useSilenceOnLeave';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { PlayCircle, StopCircle, PlusCircle, Printer, ChevronLeft, VolumeX } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { PracticeLiveTable } from './panels/PracticeLiveTable';
import { PracticeCreateDialog } from './dialogs/PracticeCreateDialog';
import { PracticeEventSelect } from './panels/PracticeEventSelect';
import { useSetPracticeEvent } from '@/hooks/race-control/usePracticeEvent';
import { PracticeNameDialog } from './dialogs/PracticeNameDialog';
import { usePracticeTiming } from '@/hooks/race-control/usePracticeTiming';
import { useIgnoredLapToast } from '@/hooks/race-control/useIgnoredLapToast';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { usePracticeSpeech } from '@/hooks/race-control/usePracticeSpeech';
import { Switch } from '@/components/ui/switch';
import { Label } from '@/components/ui/label';
import { Input } from '@/components/ui/input';
import { silenceSpeech } from '@/lib/audioOutput';
import { SPEECH_RATES } from '@/lib/practiceSpeech';
import {
  getSession,
  startSession,
  stopSession,
  type PracticeSessionDto,
  type PracticeTimingRowDto,
} from '@/lib/practiceApi';
import { toast } from 'sonner';
import { getApiErrorMessage, getApiErrorStatus } from '@/lib/errors';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';

function statusBadgeVariant(
  status: PracticeSessionDto['status'],
): 'default' | 'secondary' | 'outline' {
  if (status === 'RUNNING') return 'default';
  if (status === 'STOPPED') return 'secondary';
  return 'outline';
}

const RACE_RUNNING_HINT =
  'A race is running, so practice can start once it has finished or been stopped.';

function formatPause(seconds: number): string {
  return seconds % 60 === 0 ? `${seconds / 60} min` : `${seconds} s`;
}

export function PracticeSessionPage() {
  useSilenceOnLeave();
  const { sessionId } = useParams<{ sessionId: string }>();
  const id = parseInt(sessionId!, 10);
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [createOpen, setCreateOpen] = useState(false);
  // The transponder being named, or null when the dialog is closed
  const [naming, setNaming] = useState<PracticeTimingRowDto | null>(null);

  const {
    data: session,
    isLoading: sessionLoading,
    error: sessionError,
    isFetching: sessionFetching,
    refetch: refetchSession,
  } = useQuery({
    queryKey: raceControlQueryKeys.practice.session(id),
    queryFn: () => getSession(id),
    enabled: !isNaN(id),
    // A race starting stops practice from the server's side, so keep a running session's view fresh; an idle
    // session waits on a running race too, so Start enables when the race ends
    refetchInterval: (query) => {
      const data = query.state.data;
      const waitingOnRace = data?.status === 'IDLE' && data.raceRunning;
      return data?.status === 'RUNNING' || waitingOnRace ? 5000 : false;
    },
  });

  const { rows, unknownTransponders, isLoading: timingLoading } = usePracticeTiming(
    session ? id : null,
  );
  useIgnoredLapToast(session?.status === 'RUNNING' ? `/topic/practice/${id}/ignored-lap` : null);
  const busyTrack = useExperimentFlag('busyTrack');
  const speech = usePracticeSpeech(id, rows, session?.status === 'RUNNING', !!session && !timingLoading,
                                busyTrack);

  const eventMutation = useSetPracticeEvent(id);

  const startMutation = useMutation({
    mutationFn: () => startSession(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.session(id) });
      toast.success('Practice session started.');
    },
    onError: (err) => {
      // The server says why, such as a race running (practice and a race share the decoder)
      toast.error(getApiErrorMessage(err, 'Failed to start session.'));
      // Pick up the race that blocked it, so Start shows disabled with its hint
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.session(id) });
    },
  });

  const stopMutation = useMutation({
    mutationFn: () => stopSession(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.practice.session(id) });
      toast.success('Practice session stopped.');
    },
    onError: (err) => {
      // A race may have stopped it already, and the server says so
      toast.error(getApiErrorMessage(err, 'Failed to stop session.'));
    },
  });

  if (!session && sessionError && getApiErrorStatus(sessionError) !== 404) {
    return (
      <div className="flex flex-col items-center justify-center gap-3 h-48 text-muted-foreground text-sm">
        <p>The session could not be loaded. Check the connection and try again.</p>
        <Button size="sm" variant="outline" disabled={sessionFetching} onClick={() => void refetchSession()}>
          {sessionFetching ? 'Trying again…' : 'Try again'}
        </Button>
      </div>
    );
  }

  if (sessionLoading || !session) {
    return (
      <div className="flex items-center justify-center h-48 text-muted-foreground text-sm">
        {sessionLoading ? 'Loading session…' : 'Session not found.'}
      </div>
    );
  }

  return (
    <div className="flex flex-col h-full">
      <header className="flex items-center gap-3 px-4 py-3 border-b shrink-0">
        <Link
          to="/admin/race-control"
          className="flex items-center gap-1 text-muted-foreground hover:text-foreground transition-colors"
          aria-label="Back"
        >
          <ChevronLeft className="h-4 w-4" />
        </Link>
        <h1 className="text-base font-semibold truncate">{session.name}</h1>
        <Badge variant={statusBadgeVariant(session.status)}>{session.status}</Badge>
        <p className="text-xs text-muted-foreground hidden sm:block">
          Average of {session.bestLapN} laps, new run after a {formatPause(session.pauseSeconds)} pause
        </p>
        {session.daySpanId !== null && session.eventId !== null && (
          <Button
            size="sm"
            variant="secondary"
            disabled={stopMutation.isPending}
            onClick={async () => {
              if (session.status === 'RUNNING') {
                // A failed stop says why and leaves the session running, so stay here
                const stopped = await stopMutation.mutateAsync().then(() => true, () => false);
                if (!stopped) return;
              }
              navigate(`/race-control/event/${session.eventId}`);
            }}
          >
            {session.status === 'RUNNING' ? 'Stop practice and go back to the run order' : 'Back to the run order'}
          </Button>
        )}
        {session.daySpanId !== null ? (
          session.eventName && (
            <p className="text-xs text-muted-foreground hidden sm:block">Event: {session.eventName}</p>
          )
        ) : (
          <div className="flex items-center gap-1.5">
            <Label htmlFor="session-event" className="text-xs">Event</Label>
            <div className="w-56">
              <PracticeEventSelect
                id="session-event"
                value={session.eventId}
                disabled={eventMutation.isPending}
                onChange={(eventId) =>
                  eventMutation.mutate(eventId, {
                    onSuccess: () => toast.success(eventId === null ? 'Event cleared.' : 'Event set.'),
                    onError: (err) => toast.error(getApiErrorMessage(err, 'Failed to set the event.')),
                  })
                }
              />
            </div>
            {session.eventId === null && (
              <p className="text-xs text-warning hidden lg:block">No event chosen, so entries are not matched</p>
            )}
          </div>
        )}
        <div className="ml-auto flex items-center gap-3">
          <div className="flex items-center gap-1.5">
            <Switch
              id="speak-laps"
              checked={speech.prefs.on}
              onCheckedChange={(on) => speech.update({ on })}
            />
            <Label htmlFor="speak-laps" className="text-xs">Say lap times</Label>
          </div>
          {speech.prefs.on && (
            <div className="flex items-center gap-1.5">
              <Switch
                id="speak-first-names"
                checked={speech.prefs.firstNames}
                onCheckedChange={(firstNames) => speech.update({ firstNames })}
              />
              <Label htmlFor="speak-first-names" className="text-xs">First names only</Label>
            </div>
          )}
          {speech.prefs.on && (
            <div className="flex items-center gap-1.5">
              <Label htmlFor="speak-rate" className="text-xs">Speed</Label>
              <select
                id="speak-rate"
                className="h-8 rounded-md border border-input bg-background px-2 text-xs"
                value={speech.prefs.rate}
                onChange={(e) => speech.update({ rate: Number(e.target.value) })}
              >
                {SPEECH_RATES.map((r) => (
                  <option key={r} value={r}>{r.toFixed(1)}</option>
                ))}
              </select>
            </div>
          )}
          {speech.prefs.on && busyTrack && (
            <div className="flex flex-wrap items-center gap-1.5" data-testid="busy-track">
              <Switch
                id="busy-track"
                checked={speech.prefs.busy.on}
                onCheckedChange={(on) => speech.update({ busy: { ...speech.prefs.busy, on } })}
              />
              <Label htmlFor="busy-track" className="text-xs">Step names down when busy</Label>
              {speech.prefs.busy.on && (
                <>
                  <Label htmlFor="busy-full" className="text-xs">Full names up to</Label>
                  <CarCountInput
                    id="busy-full"
                    value={speech.prefs.busy.fullUpTo}
                    onCommit={(n) => speech.update({ busy: { ...speech.prefs.busy, fullUpTo: n } })}
                  />
                  <Label htmlFor="busy-first" className="text-xs">cars, first names up to</Label>
                  <CarCountInput
                    id="busy-first"
                    value={speech.prefs.busy.firstUpTo}
                    onCommit={(n) => speech.update({ busy: { ...speech.prefs.busy, firstUpTo: n } })}
                  />
                  <span className="text-xs text-muted-foreground">cars, then the number</span>
                </>
              )}
            </div>
          )}
          {speech.prefs.on && (
            <Button size="sm" variant="outline" onClick={() => silenceSpeech()}
                    title="Stop what is being said and drop every call waiting">
              <VolumeX className="mr-1 h-4 w-4" aria-hidden="true" />
              Silence
            </Button>
          )}
          {session.status === 'IDLE' && (
            <Button
              size="sm"
              onClick={() => startMutation.mutate()}
              disabled={startMutation.isPending || session.raceRunning}
              title={session.raceRunning ? RACE_RUNNING_HINT : undefined}
            >
              <PlayCircle className="mr-1 h-4 w-4" aria-hidden="true" />
              {startMutation.isPending ? 'Starting…' : 'Start Practice'}
            </Button>
          )}
          {session.status === 'RUNNING' && (
            <Button
              variant="destructive"
              size="sm"
              onClick={() => stopMutation.mutate()}
              disabled={stopMutation.isPending}
            >
              <StopCircle className="mr-1 h-4 w-4" aria-hidden="true" />
              {stopMutation.isPending ? 'Stopping…' : 'Stop Practice'}
            </Button>
          )}
          {session.status === 'STOPPED' && (
            <>
              <Button
                variant="outline"
                size="sm"
                onClick={() => setCreateOpen(true)}
              >
                <PlusCircle className="mr-1 h-4 w-4" aria-hidden="true" />
                New Session
              </Button>
              <Button
                variant="outline"
                size="sm"
                asChild
              >
                <Link to={`/race-control/practice/${id}/print`}>
                  <Printer className="mr-1 h-4 w-4" aria-hidden="true" />
                  Print Results
                </Link>
              </Button>
            </>
          )}
        </div>
      </header>

      <main className="flex-1 overflow-y-auto">
        {session.status === 'IDLE' && (
          <div className="flex flex-col items-center justify-center h-full text-center py-20">
            <PlayCircle className="h-12 w-12 text-muted-foreground" aria-hidden="true" />
            <h2 className="text-lg font-semibold mt-4">Session not started</h2>
            <p className="text-muted-foreground mt-1 text-sm">
              Press Start to begin timing. Transponders will be detected automatically.
            </p>
            <Button
              className="mt-6"
              onClick={() => startMutation.mutate()}
              disabled={startMutation.isPending || session.raceRunning}
              title={session.raceRunning ? RACE_RUNNING_HINT : undefined}
            >
              <PlayCircle className="mr-2 h-4 w-4" aria-hidden="true" />
              Start Practice
            </Button>
            {session.raceRunning && (
              <p className="text-sm text-muted-foreground mt-2" role="status">
                {RACE_RUNNING_HINT}
              </p>
            )}
          </div>
        )}

        {(session.status === 'RUNNING' || session.status === 'STOPPED') && (
          <>
            {unknownTransponders.length > 0 && (
              <Alert
                className="mx-4 mt-3 bg-[var(--flag-yellow)]/10 border-[var(--flag-yellow)]"
                role="alert"
              >
                <AlertDescription>
                  {unknownTransponders.length} unknown transponder
                  {unknownTransponders.length !== 1 ? 's' : ''} detected (
                  {unknownTransponders.join(', ')}).
                </AlertDescription>
              </Alert>
            )}

            <div className="mt-2">
              <PracticeLiveTable rows={rows} bestLapN={session.bestLapN} onName={setNaming} />
            </div>
          </>
        )}
      </main>

      <PracticeNameDialog
        sessionId={id}
        transponderNumber={naming?.transponderNumber ?? ''}
        currentName={naming && !naming.isUnknown ? naming.racerName : null}
        open={naming !== null}
        onOpenChange={open => {
          if (!open) setNaming(null);
        }}
      />

      <PracticeCreateDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaultEventId={session.eventId}
        onCreated={(s) => navigate(`/race-control/practice/${s.id}`)}
      />
    </div>
  );
}

/** A car-count box for the busy-track cut-offs: typed freely, and kept to 1 to 40 only when the box loses focus. */
function CarCountInput({ id, value, onCommit }: { id: string; value: number; onCommit: (n: number) => void }) {
  return (
    <Input
      id={id}
      key={value}
      type="number"
      min={1}
      max={40}
      className="h-8 w-16 text-xs"
      defaultValue={value}
      onBlur={(e) => {
        const typed = Number(e.target.value);
        if (e.target.value !== '' && typed !== value) onCommit(typed);
        else e.target.value = String(value);
      }}
    />
  );
}
