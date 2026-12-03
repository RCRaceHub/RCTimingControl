import type { LiveTimingRowDto } from '@/lib/raceControlApi';

/** How far past its average lap a car is before its lap bar turns red, in milliseconds, until the club sets another. */
export const LATE_AFTER_AVERAGE_MS = 1000;
/** Cars this close behind the one ahead, in milliseconds, are shown as running close, until the club sets another. */
export const DEFAULT_CLOSE_MS = 1000;

/*
 * The server works these values out (#966): pace, the lap in progress, no signal, predicted laps, places gained and
 * the close flag arrive on each row as `derived`, and laps down are already held back until every car has crossed
 * the line once. This file only reads them, so every board and a second UI built on the API agree.
 */

/** Where a car is in its current lap, judged against its own average lap (#479). */
export interface LapProgress {
  /** The share of an average lap run so far, 0 to 1 (the bar stays full once it is past the average). */
  fraction: number;
  /** {@code under} while the lap is shorter than the car's average, {@code at} until the club's late margin past it, then {@code late}. */
  state: 'under' | 'at' | 'late';
}

/**
 * When this device received each row's derived values, so a lap bar can keep moving between the server's messages
 * from the elapsed time the server measured, without knowing the timing laptop's clock.
 */
const receivedAt = new WeakMap<object, number>();

function receivedAtMs(derived: object, nowMs: number): number {
  const known = receivedAt.get(derived);
  if (known !== undefined) return known;
  receivedAt.set(derived, nowMs);
  return nowMs;
}

/**
 * How far a car has got round its lap, from the elapsed time the server sent and the time since this device received
 * it. Null when the server sent no lap for the car (no average lap yet, the flag taken, or the clock not running).
 *
 * @param row the car's live timing row
 * @param nowMs this device's clock now, in UTC milliseconds
 */
export function lapProgress(row: LiveTimingRowDto, nowMs: number): LapProgress | null {
  const d = row.derived;
  const average = row.avgLapMs;
  if (!d || d.lapElapsedMs == null || !d.lapState || !average) return null;
  const elapsed = d.lapElapsedMs + Math.max(0, nowMs - receivedAtMs(d, nowMs));
  return { fraction: Math.min(1, elapsed / average), state: d.lapState };
}

/** Whether a car is running to the pace its predicted laps assume: 'on', 'off', or null with no pace to judge. */
export function paceState(row: LiveTimingRowDto): 'on' | 'off' | null {
  return row.derived?.pace ?? null;
}

/** Whether the decoder has not seen the car for three of its average laps (#591), as the server judged it. */
export function signalLost(row: LiveTimingRowDto): boolean {
  return row.derived?.signalLost === true;
}

/**
 * Whether every car in the race has had at least one lap counted. Until then the order is only who crossed the
 * line first off the grid, so nobody is lapped yet.
 */
export function everyoneOffLapZero(rows: ReadonlyArray<{ lapsCompleted: number }>): boolean {
  return rows.every((row) => row.lapsCompleted >= 1);
}

/** The entry ids of the cars the decoder has not seen for a while, as the server judged each. */
export function signalLostIds(rows: ReadonlyArray<LiveTimingRowDto>): ReadonlySet<number> {
  return new Set(rows.filter(signalLost).map((row) => row.entryId));
}

/**
 * Whether a car is running close behind the one in front: the server says whether the car could count as close (same
 * lap, not the leader, a lap counted) and gives the gap, and the board's own threshold, which may differ from the
 * club's, decides. A threshold of 0 or less switches the mark off.
 */
export function isClose(row: LiveTimingRowDto, thresholdMs: number): boolean {
  const gap = row.derived?.closeGapMs;
  return thresholdMs > 0 && gap != null && gap <= thresholdMs;
}

/** Places a car has gained since the start: positive is up, negative down, null with no grid place (#479). */
export function placesGained(row: LiveTimingRowDto): number | null {
  return row.derived?.placesGained ?? null;
}

/** The laps a car is on course to have when the race ends (#479), null when the server could not tell. */
export function predictedLaps(row: LiveTimingRowDto): number | null {
  return row.derived?.predictedLaps ?? null;
}
