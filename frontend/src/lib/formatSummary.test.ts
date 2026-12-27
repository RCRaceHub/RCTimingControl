import { describe, expect, it } from 'vitest';
import { formatDifferences, formatSummary } from './formatSummary';
import type { BumpUpConfig } from '@/lib/adminApi';

const bump: BumpUpConfig = {
  type: 'BUMP_UP', qualifyingHeats: 4, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 6, bumpSpots: 2,
  qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'FTQ', racePaddingMinutes: 2,
  staggerIntervalSeconds: 5, finalsRounds: 2,
};

describe('formatSummary', () => {
  it('says how often every final runs', () => {
    expect(formatSummary(bump)).toBe('4 qualifying rounds. Every final runs 2 times, all count. Grid of 6, 2 bump up.');
  });

  it('says that only the A final repeats when it runs in legs', () => {
    expect(formatSummary({ ...bump, finalsRounds: 1, finalLegs: 3, legsCounted: 2 }))
      .toContain('The A final runs 3 times, best 2 count; other finals run once.');
  });

  it('says every final runs in legs when the event runs them that way', () => {
    expect(formatSummary({ ...bump, finalsRounds: 1, finalLegs: 3 }, true)).toContain('Every final runs 3 times in legs');
  });

  it('says finals run once', () => {
    expect(formatSummary({ ...bump, finalsRounds: 0 })).toContain('Every final runs once.');
  });
});

describe('formatDifferences', () => {
  it('lists each changed setting with both values', () => {
    expect(formatDifferences(bump, { ...bump, finalsRounds: 1, finalLegs: 3 })).toEqual([
      { label: 'Rounds of finals', from: '2', to: '1' },
      { label: 'A final legs', from: '1', to: '3' },
    ]);
  });

  it('treats absent, off and a single run as the same', () => {
    expect(formatDifferences(bump, { ...bump, finalLegs: 0, splitTiedPlaces: false, scoringSystemId: null })).toEqual([]);
  });
});
