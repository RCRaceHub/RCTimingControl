import { describe, expect, it } from 'vitest';
import type { DayPlanSpanDto, RaceFormatConfig } from '@/lib/adminApi';
import { formatBrief, spanSummary } from './daySpanSummary';

const name = (id: number) => (id === 1 ? '2WD 10th' : '4WD 10th');

function span(patch: Partial<DayPlanSpanDto>): DayPlanSpanDto {
  return {
    type: 'QUALIFYING', name: null, windowMinutes: 60, gapSeconds: 120, interlaced: true, autoAdvance: true,
    countEarlierDays: false, groups: [], ...patch,
  } as DayPlanSpanDto;
}

describe('spanSummary', () => {
  it('lists each class once and the practice heat length and start', () => {
    const result = spanSummary(span({
      type: 'SEEDED_PRACTICE', heatMinutes: 5, startType: 'GRID',
      groups: [
        { name: 'A', rounds: 2, mixClasses: false, eventClassIds: [1, 2], rules: null },
        { name: 'B', rounds: 1, mixClasses: false, eventClassIds: [1], rules: null },
      ],
    }), name);

    expect(result.classes).toBe('2WD 10th · 4WD 10th');
    expect(result.rules).toBe('2 rounds · 5 min heats · grid · 60 min');
  });

  it('names the formats of a qualifying span', () => {
    const result = spanSummary(span({
      groups: [{ name: 'A', rounds: 3, mixClasses: false, eventClassIds: [1], rules: null }],
    }), name, () => ({ type: 'BUMP_UP' }) as never);

    expect(result.rules).toBe('Bump-up · 60 min');
  });

  it('gives only the window for a break', () => {
    expect(spanSummary(span({ type: 'BREAK', windowMinutes: 40 }), name)).toEqual({ classes: '', rules: '40 min' });
  });
});

describe('formatBrief', () => {
  const bump = { type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, gridSize: 10, bumpSpots: 3 } as RaceFormatConfig;
  const points = { type: 'POINTS_FINALS', qualifyingHeats: 1, heatDurationMinutes: 4, finalsCount: 3, finalDurationMinutes: 6 } as RaceFormatConfig;
  const shikabane = { type: 'SHIKABANE', heatLaps: 0, heatDurationMinutes: 3, mains: 0 } as RaceFormatConfig;
  const timed = { type: 'TIMED', durationMinutes: 7 } as RaceFormatConfig;

  it('says how qualifying runs in a qualifying span and how the finals do in a finals span', () => {
    expect(formatBrief('QUALIFYING', bump)).toBe('Bump-up · 3 heats of 5 min');
    expect(formatBrief('FINALS', bump)).toBe('Bump-up · grid 10, bump 3');
    expect(formatBrief('QUALIFYING', points)).toBe('Points finals · 1 heat of 4 min');
    expect(formatBrief('FINALS', points)).toBe('Points finals · 3 finals of 6 min');
    expect(formatBrief('QUALIFYING', timed)).toBe('Timed · 7 min');
  });

  it('describes a Shikabane format by laps or minutes, and no mains', () => {
    expect(formatBrief('QUALIFYING', shikabane)).toBe('Shikabane · 3 min heats');
    expect(formatBrief('QUALIFYING', { ...shikabane, heatLaps: 1 } as RaceFormatConfig)).toBe('Shikabane · 1 lap');
    expect(formatBrief('FINALS', shikabane)).toBe('Shikabane · no mains');
  });

  it('says nothing for other spans or a class with no format', () => {
    expect(formatBrief('SEEDED_PRACTICE', bump)).toBe('');
    expect(formatBrief('BREAK', bump)).toBe('');
    expect(formatBrief('FINALS', undefined)).toBe('');
  });
});
