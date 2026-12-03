import type { DayPlanDayDto, DayPlanDto, RaceFormatConfig } from '@/lib/adminApi';

const DAY_MS = 24 * 60 * 60 * 1000;

function isoOf(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}

/** The first Saturday after {@code from} (local time) as an ISO date, the usual day for the next meeting. */
export function nextSaturday(from: Date): string {
  const next = new Date(from.getFullYear(), from.getMonth(), from.getDate());
  next.setDate(next.getDate() + (((6 - next.getDay()) % 7) || 7));
  return isoOf(next);
}

/** Whole days from one ISO date to another, so a copied plan's dated days keep their spacing. */
export function daysBetween(fromIso: string, toIso: string): number {
  return Math.round((Date.parse(`${toIso}T00:00:00Z`) - Date.parse(`${fromIso}T00:00:00Z`)) / DAY_MS);
}

function shifted(isoDate: string | null, days: number): string | null {
  if (!isoDate) return null;
  return new Date(Date.parse(`${isoDate}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10);
}

/**
 * A previous meeting's day plan for a new event: the same days, spans and groups, with every class id mapped to the
 * new event's class ({@code idMap}, old to new), dated days moved by {@code shiftDays}, and the saved ids dropped so
 * the server makes new rows. A class missing from the map (it could not be copied) is left out of its group.
 */
export function copiedDays(plan: DayPlanDto, idMap: Map<number, number>, shiftDays: number): DayPlanDayDto[] {
  return plan.days.map(day => ({
    planDate: shifted(day.planDate, shiftDays),
    startMinute: day.startMinute,
    spans: day.spans.map(span => ({
      ...span,
      id: undefined,
      groups: span.groups
        .map(group => ({
          ...group,
          id: undefined,
          eventClassIds: group.eventClassIds.flatMap(old => (idMap.has(old) ? [idMap.get(old)!] : [])),
        }))
        // A group whose classes were all left out has nothing to run
        .filter(group => group.eventClassIds.length > 0),
    })),
  }));
}

/** The previous meeting's per-class formats, keyed by the new event's class ids. */
export function copiedFormats(
  formats: Record<number, RaceFormatConfig>, idMap: Map<number, number>,
): Record<number, RaceFormatConfig> {
  const copied: Record<number, RaceFormatConfig> = {};
  for (const [old, format] of Object.entries(formats)) {
    const id = idMap.get(Number(old));
    if (id !== undefined) copied[id] = format;
  }
  return copied;
}
