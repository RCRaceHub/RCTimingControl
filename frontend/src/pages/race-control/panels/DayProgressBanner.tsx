import { QueryError } from '@/components/QueryError';
import { useDayProgress } from '@/hooks/race-control/useDayProgress';
import type { DayProgressDto } from '@/lib/raceControlApi';
import { behindText, clockText } from '@/lib/dayClock';
import { cn } from '@/lib/utils';

function tone(progress: DayProgressDto): string {
  if (!progress.started || Math.abs(progress.behindMinutes) <= 1) return 'text-success';
  return progress.behindMinutes > 0 ? 'text-warning' : 'text-info';
}

/**
 * The day plan's progress at the top of race control (#882): the span being run and the one after it, how far ahead
 * of or behind the plan the day is, and when it now looks like finishing beside the plan's own end. Shows nothing for
 * an event with no day plan or while the experimental day planner switch is off, so a club that does not use the
 * planner sees no change.
 */
export function DayProgressBanner({ eventId, autoRunning }: { eventId: number; autoRunning: boolean }) {
  const { data: progress, isError, refetch } = useDayProgress(eventId, autoRunning);
  if (isError) return <QueryError message="Could not load the day progress." onRetry={refetch} variant="banner" />;
  if (!progress?.planned) return null;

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
      <p className={cn('font-semibold', tone(progress))} data-testid="day-progress-behind">
        {behindText(progress.behindMinutes, progress.started)}
      </p>
      <p className="text-muted-foreground" data-testid="day-progress-end">
        Estimated end {clockText(progress.estimatedEndMinute)} (plan {clockText(progress.plannedEndMinute)})
      </p>
    </section>
  );
}
