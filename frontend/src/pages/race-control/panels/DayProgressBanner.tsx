import { Link, useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { useConfirm } from '@/components/ConfirmDialog';
import { QueryError } from '@/components/QueryError';
import { useDayProgress, useSkipDaySpan, useStartDayPractice } from '@/hooks/race-control/useDayProgress';
import type { DayProgressDto } from '@/lib/raceControlApi';
import { useMinuteOfDay } from '@/hooks/useMinuteOfDay';
import { behindText, clockText, startText } from '@/lib/dayClock';
import { cn } from '@/lib/utils';

function tone(progress: DayProgressDto): string {
  if (!progress.started || Math.abs(progress.behindMinutes) <= 1) return 'text-success';
  return progress.behindMinutes > 0 ? 'text-warning' : 'text-info';
}

/**
 * The day plan's progress at the top of race control (#882): the span being run and the one after it, how far ahead
 * of or behind the plan the day is, and when it now looks like finishing beside the plan's own end. Shows nothing for
 * an event with no day plan, so a club that does not use the
 * planner sees no change.
 */
export function DayProgressBanner({ eventId, autoRunning, canControl }: { eventId: number; autoRunning: boolean; canControl: boolean }) {
  const { data: progress, isError, refetch } = useDayProgress(eventId, autoRunning);
  const skip = useSkipDaySpan(eventId);
  const startPractice = useStartDayPractice(eventId);
  const navigate = useNavigate();
  const { confirm, dialog } = useConfirm();
  const minuteOfDay = useMinuteOfDay();
  if (isError) return <QueryError message="Could not load the day progress." onRetry={refetch} variant="banner" />;
  if (!progress?.planned) return null;

  const start = startText(progress.plannedStartMinute, progress.actualStartMinute, progress.startOffsetMinutes);
  const currentIndex = progress.spans.findIndex((s) => s.state === 'CURRENT');
  const current = currentIndex >= 0 ? progress.spans[currentIndex] : null;
  const next = currentIndex >= 0 ? progress.spans.slice(currentIndex + 1).find((s) => s.type !== 'BREAK') ?? null : null;

  return (
    <section
      className="border-b px-3 py-2 flex flex-col gap-1 text-sm"
      aria-label="Day progress"
      data-testid="day-progress"
    >
      <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Day plan</h3>
      {progress.complete && <p className="font-semibold">The planned day is complete.</p>}
      {current && (
        <p data-testid="day-progress-current">
          <span className="font-semibold">{current.name}</span>
          {current.racesTotal > 0 && (
            <span className="text-muted-foreground"> · {current.racesFinished} of {current.racesTotal} races</span>
          )}
          <span className="text-muted-foreground"> · planned {clockText(current.plannedStart)} to {clockText(current.plannedEnd)}</span>
        </p>
      )}
      {next && (
        <p className="text-muted-foreground" data-testid="day-progress-next">
          Next: {next.name} at {clockText(next.plannedStart)}
          {current && !current.autoAdvance && ' (waits for you to confirm)'}
        </p>
      )}
      {current?.type === 'FREE_PRACTICE' && current.practiceRunning && minuteOfDay >= current.plannedEnd && (
        <p className="font-semibold text-warning" data-testid="day-progress-time-up">
          The time for {current.name} was up at {clockText(current.plannedEnd)}. Practice keeps running until you stop it.
        </p>
      )}
      {current?.type === 'FREE_PRACTICE' && canControl && (
        current.practiceSessionId !== null ? (
          <Button size="sm" variant="outline" className="self-start" asChild>
            <Link to={`/race-control/practice/${current.practiceSessionId}`}>Open the practice session</Link>
          </Button>
        ) : (
          <Button
            size="sm"
            className="self-start"
            disabled={startPractice.isPending}
            onClick={async () => {
              const session = await startPractice.mutateAsync(
                { spanId: current.id, name: `${current.name} ${clockText(current.plannedStart)}` },
              ).catch(() => null);
              if (session) navigate(`/race-control/practice/${session.id}`);
            }}
          >
            Start practice session
          </Button>
        )
      )}
      {canControl && current && current.racesPending > 0 && (
        <Button
          size="sm"
          variant="outline"
          className="self-start"
          disabled={skip.isPending}
          onClick={async () => {
            const ok = await confirm({
              title: `Skip the rest of ${current.name}?`,
              description: `${current.racesPending} ${current.racesPending === 1 ? 'race that has' : 'races that have'} not reached the grid will be abandoned and the day moves on. Races already on the grid, running or finished are not touched. Skipped heats have no results, and finals are seeded from the heats that were run.`,
              confirmLabel: 'Skip',
              destructive: true,
            });
            if (ok) skip.mutate(current.id);
          }}
        >
          Skip rest of {current.name}
        </Button>
      )}
      {start && <p className="text-muted-foreground" data-testid="day-progress-start">{start}</p>}
      <p className={cn('font-semibold', tone(progress))} data-testid="day-progress-behind">
        {behindText(progress.behindMinutes, progress.started)}
      </p>
      <p className="text-muted-foreground" data-testid="day-progress-end">
        Estimated end {clockText(progress.estimatedEndMinute)} (plan {clockText(progress.plannedEndMinute)})
      </p>
      {dialog}
    </section>
  );
}
