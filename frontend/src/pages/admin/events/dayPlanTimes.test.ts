import { describe, expect, it } from 'vitest';
import { formatMinute, layoutDay, parseMinute } from './dayPlanTimes';

describe('dayPlanTimes', () => {
  it('formats and parses times of day', () => {
    expect(formatMinute(540)).toBe('09:00');
    expect(formatMinute(965)).toBe('16:05');
    expect(parseMinute('9:30')).toBe(570);
    expect(parseMinute('24:00')).toBeNull();
    expect(parseMinute('nope')).toBeNull();
  });

  it('lays spans out one after the other from the start of the day', () => {
    const layout = layoutDay({
      startMinute: 540,
      spans: [
        { type: 'QUALIFYING', name: null, windowMinutes: 120, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false, groups: [] },
        { type: 'BREAK', name: null, windowMinutes: 35, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false, groups: [] },
      ],
    });
    expect(layout.spans).toEqual([{ start: 540, end: 660 }, { start: 660, end: 695 }]);
    expect(layout.endMinute).toBe(695);
  });
});
