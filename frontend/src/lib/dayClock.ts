/** Minutes after midnight as 24-hour clock text, such as 9:05 as "09:05". */
export function clockText(minutes: number): string {
  const wrapped = ((minutes % 1440) + 1440) % 1440;
  const h = Math.floor(wrapped / 60);
  const m = wrapped % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

/** "5 min behind", "on time" and so on; a minute either way counts as on time. */
export function behindText(behindMinutes: number, started: boolean): string {
  if (!started) return 'not started';
  if (Math.abs(behindMinutes) <= 1) return 'on time';
  return behindMinutes > 0 ? `${behindMinutes} min behind` : `${-behindMinutes} min ahead`;
}

/** "Started 09:12 (planned 09:00, +12 min)", or what is planned while no race has started; null when neither is known. */
export function startText(planned: number | null, actual: number | null, offset: number | null): string | null {
  if (actual === null) return planned === null ? null : `Starts ${clockText(planned)}`;
  if (planned === null || offset === null) return `Started ${clockText(actual)}`;
  const diff = Math.abs(offset) <= 1 ? 'on time' : `${offset > 0 ? '+' : '-'}${Math.abs(offset)} min`;
  return `Started ${clockText(actual)} (planned ${clockText(planned)}, ${diff})`;
}
