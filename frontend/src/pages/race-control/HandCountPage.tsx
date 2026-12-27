import { useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { QueryError } from '@/components/QueryError';
import { useLiveTiming } from '@/hooks/race-control/useLiveTiming';
import { useManualLapCount } from '@/hooks/race-control/useManualLapCount';
import { useRunOrder } from '@/hooks/race-control/useRunOrder';
import { getApiErrorMessage } from '@/lib/errors';
import type { ManualTapDto } from '@/lib/raceControlApi';
import { cn } from '@/lib/utils';

/** How long a car's button shows what became of its last tap. */
const FEEDBACK_MS = 4_000;

/**
 * The tap page for counting laps by hand (#956): a big button for each car in the heat, pressed as the car crosses the
 * line. A tap the decoder or an earlier tap has just counted is ignored by the server and the button says so. Meant
 * for a phone or tablet beside the track; race director and admin only. Default export because it is a lazily routed
 * page.
 */
export default function HandCountPage() {
  const { eventId, raceId: raceIdParam } = useParams<{ eventId: string; raceId: string }>();
  const raceId = Number(raceIdParam);
  const runOrder = useRunOrder(Number(eventId) || null);
  const race = runOrder.data?.find((r) => r.raceId === raceId);
  const { entries, taps, count, undo } = useManualLapCount(raceId);
  const { rows } = useLiveTiming(raceId);
  const [feedback, setFeedback] = useState<Record<number, ManualTapDto>>({});
  const [showRecent, setShowRecent] = useState(false);
  const timers = useRef<Record<number, ReturnType<typeof setTimeout>>>({});

  useEffect(() => {
    const held = timers.current;
    return () => Object.values(held).forEach(clearTimeout);
  }, []);

  function showFeedback(tap: ManualTapDto | null, entryId: number) {
    clearTimeout(timers.current[entryId]);
    setFeedback((f) => {
      const next = { ...f };
      if (tap) next[entryId] = tap;
      else delete next[entryId];
      return next;
    });
    if (tap) {
      timers.current[entryId] = setTimeout(() => showFeedback(null, entryId), FEEDBACK_MS);
    }
  }

  // Taps run in parallel, so cars crossing together are not missed while one request is out
  function onTap(entryId: number) {
    count.mutateAsync(entryId).then(
      (tap) => showFeedback(tap, entryId),
      (err) => toast.error(getApiErrorMessage(err, 'Could not count that lap.')),
    );
  }

  function onUndo() {
    // Names the tap shown as the latest, so a repeated press cannot take back a second lap
    const latest = [...(taps.data ?? [])].reverse().find((t) => t.outcome === 'COUNTED' && !t.undone);
    undo.mutate(latest?.tapId, {
      onSuccess: (tap) => {
        showFeedback(null, tap.entryId);
        toast.success(`Took back the lap for ${tap.carNumber ? `#${tap.carNumber}` : tap.driver}`);
      },
      onError: (err) => toast.error(getApiErrorMessage(err, 'Nothing to take back.')),
    });
  }

  if (entries.isError) {
    return <QueryError variant="page" message="Could not load the cars in this heat." onRetry={entries.refetch} />;
  }
  const cars = entries.data ?? [];
  const lapsOf = (entryId: number) => rows.find((r) => r.entryId === entryId)?.lapsCompleted ?? 0;
  const running = race?.status === 'RUNNING';

  return (
    <div className="mx-auto flex max-w-xl flex-col gap-3 p-4">
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className="text-xs text-muted-foreground">Hand counting</p>
          <h1 className="text-xl font-semibold">
            {race ? `${race.className}, Heat ${race.heatNumber}` : 'Heat'}
          </h1>
          <p className="text-sm text-muted-foreground">{running ? 'Running' : race ? race.status.toLowerCase() : ''}</p>
        </div>
        <Button variant="outline" size="sm" asChild>
          <Link to={`/race-control/event/${eventId}`}>Back to race control</Link>
        </Button>
      </div>

      {race && !running && (
        <p className="rounded-md bg-muted p-3 text-sm">Laps can be counted while the heat is running.</p>
      )}
      <p className="text-sm text-muted-foreground">Tap a car as it crosses the line</p>

      <div className="grid grid-cols-2 gap-2.5">
        {cars.map((car) => {
          const tap = feedback[car.entryId];
          return (
            <button
              key={car.entryId}
              type="button"
              disabled={!running}
              onClick={() => onTap(car.entryId)}
              className={cn(
                'flex min-h-[76px] flex-col items-start justify-center rounded-lg border bg-card px-3 py-2 text-left disabled:opacity-50',
                tap?.outcome === 'COUNTED' && 'border-2 border-success bg-success/15',
                tap && tap.outcome !== 'COUNTED' && 'border-2 border-warning bg-warning/15',
              )}
            >
              <span className="text-xl font-bold">
                {car.carNumber ? `#${car.carNumber}` : 'No number'}
                {tap?.outcome === 'COUNTED' && ` ✓ lap ${tap.lapsAfter}`}
              </span>
              <span className="text-sm">
                {tap?.outcome === 'DUPLICATE'
                  ? 'Ignored: counted a moment ago'
                  : tap?.outcome === 'ALREADY_FLAGGED'
                    ? 'Ignored: already flagged'
                    : `${car.racerName} · ${lapsOf(car.entryId)} ${lapsOf(car.entryId) === 1 ? 'lap' : 'laps'}`}
              </span>
            </button>
          );
        })}
      </div>

      <div className="sticky bottom-0 flex gap-2 border-t bg-background py-3">
        <Button className="flex-1 pointer-coarse:min-h-11" variant="outline" onClick={onUndo} disabled={undo.isPending}>
          Undo last tap
        </Button>
        <Button className="flex-1 pointer-coarse:min-h-11" variant="outline" onClick={() => setShowRecent((v) => !v)}>
          Recent taps
        </Button>
      </div>

      {showRecent && (
        <ul className="space-y-1 text-sm" aria-label="Recent taps">
          {[...(taps.data ?? [])].reverse().slice(0, 15).map((t) => (
            <li key={t.tapId} className={cn(t.undone && 'text-muted-foreground line-through')}>
              {t.carNumber ? `#${t.carNumber}` : t.driver}
              {' · '}
              {t.outcome === 'COUNTED' ? `lap ${t.lapsAfter}` : 'ignored'}
              {t.undone && ' (taken back)'}
            </li>
          ))}
          {(taps.data ?? []).length === 0 && <li className="text-muted-foreground">No taps yet.</li>}
        </ul>
      )}
    </div>
  );
}
