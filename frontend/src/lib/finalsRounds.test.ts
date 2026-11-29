import { describe, expect, it } from 'vitest';
import { finalsRoundsSummary } from './finalsRounds';

const base = { eventClassId: 1, className: 'Buggy', rounds: 3, roundsCounted: 0, scoredRounds: [1], complete: true, rows: [] };

describe('finalsRoundsSummary', () => {
  it('says all rounds count when none are dropped', () => {
    expect(finalsRoundsSummary(base)).toBe('All 3 rounds count; lowest points wins.');
  });

  it('says how many count and that an unfinished result is provisional', () => {
    expect(finalsRoundsSummary({ ...base, roundsCounted: 2, complete: false })).toBe(
      'Best 2 of 3 rounds count; lowest points wins. Provisional until every round has finished.',
    );
  });
});
