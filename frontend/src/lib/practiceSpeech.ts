import type { PracticeTimingRowDto } from '@/lib/practiceApi';
import { firstNameOf } from '@/lib/speechNames';

/** A lap time as it is said: "12.34" seconds, or "1 minute 12.34" from a minute up. Hundredths are enough to hear. */
export function spokenLapTime(ms: number): string {
  const hundredths = Math.round(ms / 10);
  const minutes = Math.floor(hundredths / 6000);
  const seconds = ((hundredths % 6000) / 100).toFixed(2);
  return minutes > 0 ? `${minutes} minute${minutes === 1 ? '' : 's'} ${seconds}` : seconds;
}

/**
 * What is said as a driver finishes a lap: their name (or first name) and the lap time. A transponder with no name
 * is not called at all, since a time with no name means nothing to the driver, so this returns null for it.
 */
export function lapCallText(row: Pick<PracticeTimingRowDto, 'racerName' | 'isUnknown'> &
                              Partial<Pick<PracticeTimingRowDto, 'transponderNumber'>>,
                            lastLapMs: number, style: boolean | CallNames): string | null {
  const names: CallNames = style === true ? 'first' : style === false ? 'full' : style;
  if (row.isUnknown || !row.racerName.trim()) return null;
  const number = row.transponderNumber?.trim();
  if (names === 'number' && number) return `Number ${number.split('').join(' ')}, ${spokenLapTime(lastLapMs)}`;
  const spoken = names === 'first' ? firstNameOf(row.racerName) : row.racerName.trim();
  return `${spoken}, ${spokenLapTime(lastLapMs)}`;
}

/** How a practice lap call names the driver: the whole name, the first name, or the transponder number. */
export type CallNames = 'full' | 'first' | 'number';

/** The busy-track settings (experiment busyTrack): the car counts up to which names are still said. */
export interface BusyTrackPrefs {
  on: boolean;
  /** Whole names up to this many cars on track. */
  fullUpTo: number;
  /** First names up to this many cars; more than that says the number only. */
  firstUpTo: number;
}

export const DEFAULT_BUSY_TRACK: BusyTrackPrefs = { on: false, fullUpTo: 3, firstUpTo: 6 };

/** A car counts as on track for this long after its last lap, in milliseconds. */
export const ON_TRACK_WINDOW_MS = 60_000;

/** Calls this many within {@link CALL_BURST_WINDOW_MS} are a backlog, and names step down one. */
export const CALL_BURST = 4;
export const CALL_BURST_WINDOW_MS = 10_000;

/** The step a driver's name is said at, for {@code cars} on track, never louder than {@code base}. */
export function namesForBusyTrack(cars: number, prefs: BusyTrackPrefs, base: CallNames, backlog: boolean): CallNames {
  if (!prefs.on) return base;
  let level = cars <= prefs.fullUpTo ? 0 : cars <= prefs.firstUpTo ? 1 : 2;
  if (backlog) level += 1;
  const floor = base === 'full' ? 0 : base === 'first' ? 1 : 2;
  const names: CallNames[] = ['full', 'first', 'number'];
  return names[Math.min(2, Math.max(level, floor))];
}

/** Cut-offs typed or loaded: whole numbers from 1 to 40 with the first-name limit at least the full-name one. */
export function clampBusyTrack(value: Partial<BusyTrackPrefs> | null | undefined): BusyTrackPrefs {
  const whole = (n: unknown, fallback: number) => {
    const v = Math.round(Number(n));
    return Number.isFinite(v) ? Math.min(40, Math.max(1, v)) : fallback;
  };
  const fullUpTo = whole(value?.fullUpTo, DEFAULT_BUSY_TRACK.fullUpTo);
  const firstUpTo = Math.max(fullUpTo, whole(value?.firstUpTo, DEFAULT_BUSY_TRACK.firstUpTo));
  return { on: value?.on === true, fullUpTo, firstUpTo };
}

/** How long a lap call may wait behind others before it is dropped: a lap time read out late is no use. */
export const LAP_CALL_STALE_MS = 8000;

/** The speed range for lap calls, in steps of 0.1; 1 is normal speed. */
export const SPEECH_RATE_MIN = 1;
export const SPEECH_RATE_MAX = 2;

/** Every speed offered: 1.0 to 2.0 in steps of 0.1. */
export const SPEECH_RATES: number[] = Array.from({ length: 11 }, (_, i) => 1 + i / 10);

/** A speed typed or loaded, kept to the range and to one decimal place; anything unreadable is normal speed. */
export function clampSpeechRate(value: unknown): number {
  const n = Number(value);
  if (!Number.isFinite(n)) return 1;
  const stepped = Math.round(n * 10) / 10;
  return Math.min(SPEECH_RATE_MAX, Math.max(SPEECH_RATE_MIN, stepped));
}

/**
 * The laps completed between two views of the live table, each as the text to say: a driver whose lap count went up
 * since {@code before} (their lap counts by transponder). A driver not in {@code before} counts from none, so a
 * driver's first lap in the session is called. A driver who gained several laps between two views is called once, for
 * the last. A driver with no name is left out.
 */
export function newLapCalls(before: Map<string, number>, rows: PracticeTimingRowDto[],
                            style: boolean | CallNames | ((row: PracticeTimingRowDto) => CallNames)): string[] {
  const calls: string[] = [];
  for (const row of rows) {
    const previous = before.get(row.transponderNumber) ?? 0;
    if (row.laps > previous && row.lastLapMs != null && row.lastLapMs > 0) {
      const text = lapCallText(row, row.lastLapMs, typeof style === 'function' ? style(row) : style);
      if (text) calls.push(text);
    }
  }
  return calls;
}
