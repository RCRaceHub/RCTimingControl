import { predictedLaps } from '@/lib/lapProgress';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

/**
 * The laps a car is on course to finish a timed race with (#479), as the server worked them out from its average lap
 * and the time left (#966); a dash when it could not tell.
 */
export function PredictedLaps({ row }: { row: LiveTimingRowDto }) {
  return <>{predictedLaps(row) ?? '—'}</>;
}
