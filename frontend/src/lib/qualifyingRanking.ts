/** What a qualifying table needs to say how its rows are ranked, from the server's `rankedBy` and `consecutiveLaps`. */
export type RankedBy = {
  rankedBy?: 'POINTS' | 'TOTAL_LAPS' | 'FASTEST_LAP' | 'CONSECUTIVE_LAPS';
  consecutiveLaps?: number | null;
};

/** The heading of the best-run column, or null when the table is not ranked by consecutive laps. */
export function runColumnHeading(table: RankedBy): string | null {
  return table.rankedBy === 'CONSECUTIVE_LAPS' ? `Best ${table.consecutiveLaps ?? 3} laps` : null;
}

/** One line under a table saying how it is ranked, or null for the usual laps order and low points (which say so). */
export function rankingNote(table: RankedBy): string | null {
  if (table.rankedBy === 'FASTEST_LAP') {
    return 'Ranked by best single lap in any heat. A tie goes to the driver with more laps.';
  }
  if (table.rankedBy === 'CONSECUTIVE_LAPS') {
    const n = table.consecutiveLaps ?? 3;
    return `Ranked by the best ${n} laps in a row within one heat. A driver with fewer than ${n} laps in a row is listed after everyone who has a full run, by most laps, then best lap.`;
  }
  return null;
}
