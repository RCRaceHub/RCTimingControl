import type { EntrySearchResult } from '@/lib/raceControlApi';

/** An entry's transponder numbers, primary first, however many it has (#1177). */
export function transponderNumbers(entry: EntrySearchResult): string[] {
  return (
    entry.transponders ??
    [
      entry.transponderNumber,
      entry.secondaryTransponderNumber,
      entry.thirdTransponderNumber,
      entry.fourthTransponderNumber,
    ].filter((n): n is string => Boolean(n))
  );
}

/** An entry's transponders for display, primary first: "#1234" or "#1234 / #5678 / #9012". */
export function transponderLabel(entry: EntrySearchResult): string {
  return transponderNumbers(entry)
    .map(n => `#${n}`)
    .join(' / ');
}
