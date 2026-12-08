import type { DayPlanSpanDto, DaySpanType, RaceFormatConfig } from '@/lib/adminApi';
import { DEFAULT_GAP_SECONDS } from '@/lib/adminApi';

/** The span types that every entered class has to be in a group of before heats can be made. */
const NEEDS_EVERY_CLASS: ReadonlySet<DaySpanType> = new Set<DaySpanType>(['QUALIFYING', 'FINALS']);

/** The index of the group of {@code span} that holds the class, or -1 when no group does. */
export function groupOfClass(span: DayPlanSpanDto, eventClassId: number): number {
  return span.groups.findIndex(g => g.eventClassIds.includes(eventClassId));
}

/**
 * Puts a class into one group of a span (or into none when {@code groupIndex} is null), taking it out of whichever
 * group held it, since a class is in one group per span. A group left with fewer than two classes stops mixing them.
 */
export function assignClass(span: DayPlanSpanDto, eventClassId: number, groupIndex: number | null): DayPlanSpanDto {
  return {
    ...span,
    groups: span.groups.map((group, i) => {
      const without = group.eventClassIds.filter(id => id !== eventClassId);
      const eventClassIds = i === groupIndex ? [...without, eventClassId] : without;
      return { ...group, eventClassIds, mixClasses: eventClassIds.length > 1 && group.mixClasses };
    }),
  };
}

/**
 * The classes a qualifying or finals span still needs a group for: a class that is in no group of any span of that
 * type anywhere in the plan. A class has one continuous set of qualifying or finals, which may carry over to the
 * next day, so a span of another day holding it is enough. {@code planSpans} is every span of every day (the span's own day alone when omitted). Other
 * span types may leave a class out, so they never list one.
 */
export function classesNeedingAGroup(span: DayPlanSpanDto, eventClassIds: number[],
                                     planSpans: DayPlanSpanDto[] = [span],
                                     classFormats: Record<number, RaceFormatConfig> = {}): number[] {
  if (!NEEDS_EVERY_CLASS.has(span.type)) return [];
  const sameType = planSpans.filter(s => s.type === span.type);
  // A heats-only class (Reedy Invitational) has no finals, so a finals span never needs a group for it
  const needs = (id: number) => !(span.type === 'FINALS' && (classFormats[id] as { heatsOnly?: boolean } | undefined)?.heatsOnly === true);
  return eventClassIds.filter(id => needs(id) && sameType.every(s => groupOfClass(s, id) < 0));
}

/**
 * The longest gap between races, in seconds, among the formats of the given classes for a span of this type (a finals
 * span reads each format's finals gap, any other the qualifying gap), or null when none has one (a timed format is
 * one race and sets none). A span copies this when a class joins it or a format changes, so the format's pause is the
 * span's starting gap; the span's own box can still override it.
 */
export function longestFormatGap(eventClassIds: number[], formats: Record<number, RaceFormatConfig>,
                                 spanType: DaySpanType): number | null {
  const gaps = eventClassIds.flatMap(id => {
    const gap = formatGap(formats[id], spanType);
    return gap == null ? [] : [gap];
  });
  return gaps.length === 0 ? null : Math.max(...gaps);
}

/** A format's gap between races for a span of this type, or null for a timed format or none (see {@link longestFormatGap}). */
export function formatGap(format: RaceFormatConfig | undefined, spanType: DaySpanType): number | null {
  if (!format || format.type === 'TIMED') return null;
  return (spanType === 'FINALS' ? format.finalsGapSeconds : format.qualifyingGapSeconds) ?? DEFAULT_GAP_SECONDS;
}
