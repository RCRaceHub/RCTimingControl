import { describe, expect, it } from 'vitest';
import type { DayPlanDto } from '@/lib/adminApi';
import { copiedDays, copiedFormats, daysBetween, nextSaturday } from './copyMeeting';

describe('nextSaturday', () => {
  it('gives the coming Saturday from a weekday', () => {
    expect(nextSaturday(new Date(2026, 11, 3))).toBe('2026-12-05');
  });

  it('gives the following week when today is Saturday', () => {
    expect(nextSaturday(new Date(2026, 11, 5))).toBe('2026-12-12');
  });

  it('gives the day after on a Friday', () => {
    expect(nextSaturday(new Date(2026, 11, 4))).toBe('2026-12-05');
  });
});

describe('daysBetween', () => {
  it('counts whole days across a month end', () => {
    expect(daysBetween('2026-11-28', '2026-12-05')).toBe(7);
  });
});

const plan = {
  eventId: 1, problems: [], classFormats: { 10: { type: 'TIMED' }, 11: { type: 'TIMED' } },
  days: [
    { dayNumber: 1, planDate: '2026-11-28', startMinute: 540, spans: [
      { id: 7, type: 'QUALIFYING', name: null, windowMinutes: 60, gapSeconds: 120, interlaced: false,
        autoAdvance: true, countEarlierDays: false,
        groups: [{ id: 3, name: 'Group 1', rounds: 3, mixClasses: true, eventClassIds: [10, 11, 12], rules: null }] },
    ] },
    { dayNumber: 2, planDate: null, startMinute: 600, spans: [] },
  ],
} as unknown as DayPlanDto;

describe('copiedDays', () => {
  const copied = copiedDays(plan, new Map([[10, 20], [11, 21]]), 7);

  it('maps classes, drops ones that were not copied and drops saved ids', () => {
    const span = copied[0].spans[0];
    expect(span.groups[0].eventClassIds).toEqual([20, 21]);
    expect(span.id).toBeUndefined();
    expect(span.groups[0].id).toBeUndefined();
  });

  it('moves dated days and leaves undated ones', () => {
    expect(copied[0].planDate).toBe('2026-12-05');
    expect(copied[1].planDate).toBeNull();
  });
});

describe('copiedDays with classes left out', () => {
  it('drops a group left with no classes', () => {
    expect(copiedDays(plan, new Map([[99, 5]]), 0)[0].spans[0].groups).toEqual([]);
  });
});

describe('copiedFormats', () => {
  it('re-keys formats to the new classes', () => {
    expect(Object.keys(copiedFormats(plan.classFormats, new Map([[10, 20]])))).toEqual(['20']);
  });
});
