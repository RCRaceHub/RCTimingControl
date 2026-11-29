import type { DayPlanDayDto, DaySpanType } from '@/lib/adminApi';

/** What a new span of each type starts with: a name and a target window in minutes. */
export const SPAN_DEFAULTS: Record<DaySpanType, { label: string; windowMinutes: number }> = {
  FREE_PRACTICE: { label: 'Free practice', windowMinutes: 30 },
  SEEDED_PRACTICE: { label: 'Practice', windowMinutes: 60 },
  QUALIFYING: { label: 'Qualifying', windowMinutes: 120 },
  FINALS: { label: 'Finals', windowMinutes: 150 },
  ONE_OFF: { label: 'One-off race', windowMinutes: 30 },
  BREAK: { label: 'Break', windowMinutes: 30 },
};

/** The three kinds of practice a practice span can be, and what each means. */
export type PracticeKind = 'FREE' | 'TIMED' | 'SEEDED';

/** The practice kinds in the order the Practice type control shows them. */
export const PRACTICE_KINDS: { value: PracticeKind; label: string }[] = [
  { value: 'FREE', label: 'Free practice' },
  { value: 'TIMED', label: 'Timed practice' },
  { value: 'SEEDED', label: 'Seeded practice' },
];

/** The kind of a practice span: free (open track, no heats), timed (heats, results ignored) or seeded (heats that seed qualifying). */
export function practiceKind(span: { type: DaySpanType; seedsQualifying?: boolean }): PracticeKind | null {
  if (span.type === 'FREE_PRACTICE') return 'FREE';
  if (span.type === 'SEEDED_PRACTICE') return span.seedsQualifying === false ? 'TIMED' : 'SEEDED';
  return null;
}

/** What a span is called: its own name, else its kind in words (a practice span says which kind of practice it is). */
export function spanLabel(span: { type: DaySpanType; name: string | null; seedsQualifying?: boolean }): string {
  const kind = practiceKind(span);
  return span.name || (kind ? PRACTICE_KINDS.find(k => k.value === kind)!.label : SPAN_DEFAULTS[span.type].label);
}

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

/** The shortest a span can be dragged to, and the step a drag snaps to, in minutes. */
export const MIN_SPAN_MINUTES = 5;

/** The longest window the server accepts, a whole day. */
export const MAX_SPAN_MINUTES = 1440;
export const SNAP_MINUTES = 5;

/** A drag distance in minutes rounded to the snap step. */
export function snapMinutes(minutes: number): number {
  return Math.round(minutes / SNAP_MINUTES) * SNAP_MINUTES;
}

/**
 * The spans with the one at {@code index} given a new target window, kept between {@link MIN_SPAN_MINUTES} and
 * {@link MAX_SPAN_MINUTES}. The spans after it keep their own windows and so shift along, and the day's estimated end
 * follows.
 */
export function resizeSpan<T extends { windowMinutes: number }>(spans: T[], index: number, windowMinutes: number): T[] {
  const next = Math.min(MAX_SPAN_MINUTES, Math.max(MIN_SPAN_MINUTES, Math.round(windowMinutes)));
  return spans.map((span, i) => (i === index ? { ...span, windowMinutes: next } : span));
}

/** The spans with the one at {@code from} moved to position {@code to}; out of range or no move returns them as they are. */
export function moveSpan<T>(spans: T[], from: number, to: number): T[] {
  if (from === to || from < 0 || to < 0 || from >= spans.length || to >= spans.length) return spans;
  const next = [...spans];
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved);
  return next;
}
