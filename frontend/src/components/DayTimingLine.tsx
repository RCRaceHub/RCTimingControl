import { useDayProgress } from '@/hooks/race-control/useDayProgress';
import { clockText, startText } from '@/lib/dayClock';
import { cn } from '@/lib/utils';

/**
 * When the day started against its plan and when it now looks like finishing (#1031), on one line: "Started 09:12
 * (planned 09:00, +12 min) · Est. finish 16:48". The estimate follows the live run order, so it is worked out again
 * as races finish. An event with no plan shows its estimated finish from the races still to run; one with nothing to
 * estimate shows nothing. Shared by race control's header, the event page and the Events list so they always agree.
 */
export function DayTimingLine({ eventId, className }: { eventId: number; className?: string }) {
  const { data: progress } = useDayProgress(eventId);
  if (!progress) return null;
  const start = startText(progress.plannedStartMinute, progress.actualStartMinute, progress.startOffsetMinutes);
  const hasEstimate = progress.estimateBasis !== 'NONE' && !progress.complete && progress.estimatedEndMinute > 0;
  if (!start && !hasEstimate) return null;
  const late = (progress.startOffsetMinutes ?? 0) > 1;
  return (
    <span className={cn('text-xs text-muted-foreground', className)} data-testid="day-timing">
      {start && <span className={cn(late && 'text-warning')}>{start}</span>}
      {start && hasEstimate && ' · '}
      {hasEstimate && (
        <span>Est. finish {clockText(progress.estimatedEndMinute)}{progress.estimateBasis === 'RUN_ORDER' && ' (from the run order)'}</span>
      )}
    </span>
  );
}
