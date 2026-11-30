import { describe, expect, it } from 'vitest';
import type { DayPlanSpanDto, RaceFormatConfig } from '@/lib/adminApi';
import { assignClass, classesNeedingAGroup, groupOfClass, longestFormatGap } from './dayPlanClasses';

const span = (type: DayPlanSpanDto['type'], groups: number[][], mix = false): DayPlanSpanDto => ({
  type, name: null, windowMinutes: 60, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false,
  groups: groups.map((ids, i) => ({ name: `G${i + 1}`, rounds: 1, mixClasses: mix, eventClassIds: ids, rules: null })),
});

describe('dayPlanClasses', () => {
  it('finds the group a class is in, or -1', () => {
    const s = span('QUALIFYING', [[1], [2]]);
    expect(groupOfClass(s, 2)).toBe(1);
    expect(groupOfClass(s, 9)).toBe(-1);
  });

  it('moves a class between groups so it is in only one', () => {
    const moved = assignClass(span('QUALIFYING', [[1, 2], [3]]), 1, 1);
    expect(moved.groups.map(g => g.eventClassIds)).toEqual([[2], [3, 1]]);
  });

  it('takes a class out of every group when none is chosen', () => {
    expect(assignClass(span('QUALIFYING', [[1, 2]]), 1, null).groups[0].eventClassIds).toEqual([2]);
  });

  it('stops mixing a group left with one class', () => {
    const moved = assignClass(span('QUALIFYING', [[1, 2], []], true), 2, 1);
    expect(moved.groups[0].mixClasses).toBe(false);
  });

  it('asks for a group only in qualifying and finals spans', () => {
    expect(classesNeedingAGroup(span('QUALIFYING', [[1]]), [1, 2])).toEqual([2]);
    expect(classesNeedingAGroup(span('FINALS', []), [1])).toEqual([1]);
    expect(classesNeedingAGroup(span('SEEDED_PRACTICE', []), [1])).toEqual([]);
  });

  it('does not ask again for a class that has its finals in a span of another day', () => {
    const dayOne = span('FINALS', [[1]]);
    const dayTwo = span('FINALS', [[2]]);
    expect(classesNeedingAGroup(dayOne, [1, 2], [dayOne, dayTwo])).toEqual([]);
    expect(classesNeedingAGroup(dayOne, [1, 2, 3], [dayOne, dayTwo])).toEqual([3]);
  });
});

describe('longestFormatGap', () => {
  const timed = { type: 'TIMED' } as RaceFormatConfig;
  const shikabane = { type: 'SHIKABANE', qualifyingGapSeconds: 300, finalsGapSeconds: 60 } as RaceFormatConfig;
  const bumpUp = { type: 'BUMP_UP' } as RaceFormatConfig;

  it('takes the longest gap of the classes for the span type, reading an older format as 120 seconds', () => {
    expect(longestFormatGap([1, 2], { 1: bumpUp, 2: shikabane }, 'QUALIFYING')).toBe(300);
    expect(longestFormatGap([1, 2], { 1: bumpUp, 2: shikabane }, 'FINALS')).toBe(120);
    expect(longestFormatGap([2], { 2: shikabane }, 'FINALS')).toBe(60);
    expect(longestFormatGap([1], { 1: bumpUp }, 'QUALIFYING')).toBe(120);
  });

  it('is null when no class has a format that sets one', () => {
    expect(longestFormatGap([1, 3], { 1: timed }, 'QUALIFYING')).toBeNull();
  });
});
