import { paceState } from '@/lib/lapProgress';
import { useRowIcon } from '@/components/RowIconsContext';
import { StateIcon } from '@/components/StateIcon';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

/**
 * A thumbs up beside a driver's name while the car is on pace to make the laps {@code PredictedLaps} shows (#479),
 * and a thumbs down once it is off pace: its last lap slower than its average, or the current lap running late. The
 * server judges it (#966); nothing shows for a car with no average yet.
 */
export function PaceIcon({ row, className }: { row: LiveTimingRowDto; className?: string }) {
  const shown = useRowIcon('pace');
  const pace = paceState(row);
  if (!shown || !pace) return null;
  return <StateIcon kind={pace === 'on' ? 'on-pace' : 'off-pace'} className={className} />;
}
