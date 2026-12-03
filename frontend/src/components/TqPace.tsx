import { predictedLaps } from '@/lib/lapProgress';
import type { LiveQualifyingRow } from '@/lib/boardsApi';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';
import { tqPaceText } from '@/pages/boards/boardFormat';

/**
 * A line comparing the running heat's leader with the event's top qualifier (#531). The leader's predicted laps come
 * from the server (#966); draws nothing until there is something to compare.
 */
export function TqPace({ leader, tq, className }: {
  leader: LiveTimingRowDto | undefined;
  tq: LiveQualifyingRow | undefined;
  className?: string;
}) {
  const text = tqPaceText(leader, tq, leader ? predictedLaps(leader) : null);
  return text ? <div className={className} aria-label="Pace against the top qualifier">{text}</div> : null;
}
