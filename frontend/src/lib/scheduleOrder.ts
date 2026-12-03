/** Local date as YYYY-MM-DD, the form an event's date is sent in. */
function isoDay(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}

/**
 * The schedule with today's and coming meetings first, soonest at the top, then past meetings newest first (experimental
 * switch scheduleToday). Dates are compared as plain days, so a meeting today is never "past".
 */
export function todayFirst<T extends { eventDate: string }>(events: T[], now: Date): T[] {
  const today = isoDay(now);
  const coming = events.filter(e => e.eventDate >= today).sort((a, b) => a.eventDate.localeCompare(b.eventDate));
  const past = events.filter(e => e.eventDate < today).sort((a, b) => b.eventDate.localeCompare(a.eventDate));
  return [...coming, ...past];
}
