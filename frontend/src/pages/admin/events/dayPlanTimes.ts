import type { DayPlanDayDto, DaySpanType } from '@/lib/adminApi';

/** What a new span of each type starts with: a name and a target window in minutes. */
export const SPAN_DEFAULTS: Record<DaySpanType, { label: string; windowMinutes: number }> = {
  FREE_PRACTICE: { label: 'Free practice', windowMinutes: 30 },
  SEEDED_PRACTICE: { label: 'Seeded practice', windowMinutes: 60 },
  QUALIFYING: { label: 'Qualifying', windowMinutes: 120 },
  FINALS: { label: 'Finals', windowMinutes: 150 },
  ONE_OFF: { label: 'One-off race', windowMinutes: 30 },
  BREAK: { label: 'Break', windowMinutes: 30 },
};

/** Minutes after midnight as HH:MM. */
export function formatMinute(minute: number): string {
  const h = Math.floor(minute / 60) % 24;
  const m = minute % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

/** HH:MM to minutes after midnight, or null when the text is not a time. */
export function parseMinute(text: string): number | null {
  const match = /^(\d{1,2}):(\d{2})$/.exec(text.trim());
  if (!match) return null;
  const h = Number(match[1]);
  const m = Number(match[2]);
  return h < 24 && m < 60 ? h * 60 + m : null;
}

/**
 * Each span's start and end from the day's start and the spans' target windows, plus the day's end. This is the
 * estimate from the windows alone: stretching a span to fit its heats is added when heat counts are known.
 */
export function layoutDay(day: Pick<DayPlanDayDto, 'startMinute' | 'spans'>) {
  let cursor = day.startMinute;
  const spans = day.spans.map(span => {
    const start = cursor;
    cursor += span.windowMinutes;
    return { start, end: cursor };
  });
  return { spans, endMinute: cursor };
}
