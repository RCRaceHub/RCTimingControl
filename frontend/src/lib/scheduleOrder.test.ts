import { describe, expect, it } from 'vitest';
import { todayFirst } from './scheduleOrder';

describe('todayFirst', () => {
  it('puts today and coming meetings first, soonest first, then past ones newest first', () => {
    const events = ['2026-10-01', '2026-12-20', '2026-12-03', '2026-11-01', '2027-01-10'].map(eventDate => ({ eventDate }));
    expect(todayFirst(events, new Date(2026, 11, 3)).map(e => e.eventDate))
      .toEqual(['2026-12-03', '2026-12-20', '2027-01-10', '2026-11-01', '2026-10-01']);
  });
});
