import type { DayPlanSpanDto, DaySpanType } from '@/lib/adminApi';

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
 * The classes a span still needs a group for: every class in a qualifying or finals span that no group holds.
 * Other span types may leave a class out, so they never list one.
 */
export function classesNeedingAGroup(span: DayPlanSpanDto, eventClassIds: number[]): number[] {
  if (!NEEDS_EVERY_CLASS.has(span.type)) return [];
  return eventClassIds.filter(id => groupOfClass(span, id) < 0);
}
