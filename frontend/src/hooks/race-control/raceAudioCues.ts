import type { LapPace } from '@/lib/sounds';

/**
 * Whether the lap just counted was a new personal best, for the lap beep. {@code previousBestMs} is the
 * driver's best before this passing. The row's best already includes the lap, so comparing the last lap with
 * it (as the cockpit did) can never find an improvement; a first timed lap has nothing to improve on.
 */
export function isImprovingLap(previousBestMs: number | undefined, row: { bestLapMs: number | null }): boolean {
  return previousBestMs !== undefined && row.bestLapMs !== null && row.bestLapMs < previousBestMs;
}

/** A lap within this share of the driver's best counts as on pace. */
export const ON_PACE_TOLERANCE = 0.02;

/**
 * How the lap just counted compares with the driver's best before it: faster when it is a new best, on pace when
 * it is within {@link ON_PACE_TOLERANCE} of that best (or there is nothing to compare with), slower otherwise.
 */
export function lapPace(
  previousBestMs: number | undefined,
  row: { bestLapMs: number | null; lastLapMs?: number | null },
): LapPace {
  if (isImprovingLap(previousBestMs, row)) return 'faster';
  if (previousBestMs === undefined || row.lastLapMs == null) return 'onPace';
  return row.lastLapMs <= previousBestMs * (1 + ON_PACE_TOLERANCE) ? 'onPace' : 'slower';
}
