import type { DayPlanSpanDto, RaceFormatConfig } from '@/lib/adminApi';

/** The two lines a timeline block shows for a span: the classes in it, and its headline rules. */
export interface SpanSummary {
  classes: string;
  rules: string;
}

const RULE_NAMES: Record<string, string> = {
  TIMED: 'Timed',
  BUMP_UP: 'Bump-up',
  POINTS_FINALS: 'Points finals',
  SHIKABANE: 'Shikabane',
};

const START_NAMES: Record<string, string> = { STAGGER: 'stagger', GRID: 'grid', ROLLING: 'rolling' };

/**
 * What a span holds, in a few words, for its block on the timeline: the classes of its groups (each once, in the
 * order they appear), then for a practice span its own heat length and start, and for a qualifying or finals span the
 * format names of the classes in it. {@code className} turns an event class id into a name and {@code formatOf} into
 * the format the class runs to.
 */
export function spanSummary(
  span: DayPlanSpanDto,
  className: (eventClassId: number) => string,
  formatOf: (eventClassId: number) => RaceFormatConfig | undefined = () => undefined,
): SpanSummary {
  const ids = [...new Set(span.groups.flatMap(g => g.eventClassIds))];
  const classes = ids.map(className).join(' · ');
  const parts: string[] = [];
  if (span.type === 'FREE_PRACTICE' || span.type === 'SEEDED_PRACTICE') {
    const rounds = Math.max(0, ...span.groups.map(g => g.rounds));
    if (span.type === 'SEEDED_PRACTICE' && rounds > 0) parts.push(`${rounds} round${rounds === 1 ? '' : 's'}`);
    if (span.heatMinutes) parts.push(`${span.heatMinutes} min heats`);
    if (span.startType) parts.push(START_NAMES[span.startType] ?? span.startType.toLowerCase());
  } else if (span.type === 'QUALIFYING' || span.type === 'FINALS') {
    const names = [...new Set(ids.map(id => formatOf(id)).map(f => (f ? RULE_NAMES[f.type] : null)).filter(Boolean))];
    if (names.length > 0) parts.push(names.join(' / '));
    if (span.groups.length > 1) parts.push(`${span.groups.length} groups`);
  }
  parts.push(`${span.windowMinutes} min`);
  return { classes, rules: parts.join(' · ') };
}
