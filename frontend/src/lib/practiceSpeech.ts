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
export function lapCallText(row: Pick<PracticeTimingRowDto, 'racerName' | 'isUnknown'>, lastLapMs: number,
                            firstNameOnly: boolean): string | null {
  const spoken = firstNameOnly ? firstNameOf(row.racerName) : row.racerName.trim();
  if (row.isUnknown || !spoken) return null;
  return `${spoken}, ${spokenLapTime(lastLapMs)}`;
}

/** How long a lap call may wait behind others before it is dropped: a lap time read out late is no use. */
export const LAP_CALL_STALE_MS = 8000;

/** The speed range for lap calls, and its step; 1 is normal speed. */
export const SPEECH_RATE_MIN = 1;
export const SPEECH_RATE_MAX = 2;
export const SPEECH_RATE_STEP = 0.1;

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
                            firstNameOnly: boolean): string[] {
  const calls: string[] = [];
  for (const row of rows) {
    const previous = before.get(row.transponderNumber) ?? 0;
    if (row.laps > previous && row.lastLapMs != null && row.lastLapMs > 0) {
      const text = lapCallText(row, row.lastLapMs, firstNameOnly);
      if (text) calls.push(text);
    }
  }
  return calls;
}
