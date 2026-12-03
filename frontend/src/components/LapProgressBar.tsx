import { lapProgress } from '@/lib/lapProgress';
import { useTick } from '@/lib/tick';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';
import { cn } from '@/lib/utils';

const COLOURS = { under: 'bg-success', at: 'bg-warning', late: 'bg-destructive' } as const;

/**
 * A thin bar for how far the car is round its lap against its average (#479): green while under the average,
 * yellow at it, red once past the club's late margin, as the server judges it (#966), and it keeps moving between the
 * server's messages from the lap time the server sent. Empty space when the car has no average yet. It re-renders by itself
 * four times a second, so the table around it does not.
 */
export function LapProgressBar({ row, className }: { row: LiveTimingRowDto; className?: string }) {
  const progress = lapProgress(row, useTick());
  return (
    <div className={cn('h-2 w-full overflow-hidden rounded bg-foreground/20', className)} aria-hidden="true">
      {progress && (
        <div
          data-testid="lap-progress"
          data-state={progress.state}
          className={cn('h-full', COLOURS[progress.state])}
          style={{ width: `${Math.round(progress.fraction * 100)}%` }}
        />
      )}
    </div>
  );
}
