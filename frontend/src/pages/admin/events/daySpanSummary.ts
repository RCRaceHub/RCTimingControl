import type { DayPlanSpanDto, RaceFormatConfig } from '@/lib/adminApi';

/** The two lines a timeline block shows for a span: the classes in it, and its headline rules. */
export interface SpanSummary {
  classes: string;
  rules: string;
}

const RULE_NAMES: Record<RaceFormatConfig['type'], string> = {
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
    if (span.type === 'FREE_PRACTICE') parts.push('open track');
    if (span.type === 'SEEDED_PRACTICE' && span.seedsQualifying === false) parts.push('results not used');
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

/**
 * A class's format in a few words for one span of a day: how its qualifying runs in a qualifying span, how its
 * finals do in a finals span, and nothing for any other span. For a cell of the classes-by-span grid.
 */
export function formatBrief(spanType: DayPlanSpanDto['type'], format: RaceFormatConfig | undefined): string {
  if (!format || (spanType !== 'QUALIFYING' && spanType !== 'FINALS')) return '';
  const name = RULE_NAMES[format.type];
  const qualifying = spanType === 'QUALIFYING';
  const heats = (count: number, minutes: number) => `${count} ${count === 1 ? 'heat' : 'heats'} of ${minutes} min`;
  switch (format.type) {
    case 'TIMED':
      return `${name} · ${format.durationMinutes} min`;
    case 'BUMP_UP':
      return qualifying
        ? `${name} · ${heats(format.qualifyingHeats, format.heatDurationMinutes)}`
        : `${name} · grid ${format.gridSize}, bump ${format.bumpSpots}`;
    case 'POINTS_FINALS':
      return qualifying
        ? `${name} · ${heats(format.qualifyingHeats, format.heatDurationMinutes)}`
        : `${name} · ${format.finalsCount} ${format.finalsCount === 1 ? 'final' : 'finals'} of ${format.finalDurationMinutes} min`;
    case 'SHIKABANE':
      if (qualifying) {
        return `${name} · ${format.heatLaps > 0 ? `${format.heatLaps} ${format.heatLaps === 1 ? 'lap' : 'laps'}` : `${format.heatDurationMinutes} min heats`}`;
      }
      return format.mains > 0 ? `${name} · ${format.mains} ${format.mains === 1 ? 'main' : 'mains'}` : `${name} · no mains`;
    default:
      return '';
  }
}
