import { describe, expect, it } from 'vitest';
import { MAX_SPAN_MINUTES, MIN_SPAN_MINUTES, formatMinute, layoutDay, moveSpan, parseMinute, resizeSpan, snapMinutes } from './dayPlanTimes';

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

  it('snaps a drag to five minutes and never shrinks a span below the minimum', () => {
    expect(snapMinutes(12)).toBe(10);
    expect(snapMinutes(13)).toBe(15);
    const spans = [{ windowMinutes: 30 }, { windowMinutes: 60 }];
    expect(resizeSpan(spans, 0, 45)).toEqual([{ windowMinutes: 45 }, { windowMinutes: 60 }]);
    expect(resizeSpan(spans, 1, 1)[1].windowMinutes).toBe(MIN_SPAN_MINUTES);
    expect(resizeSpan(spans, 1, 5000)[1].windowMinutes).toBe(MAX_SPAN_MINUTES);
  });

  it('moves a span to a new place and ignores a move that goes nowhere', () => {
    const spans = ['a', 'b', 'c'];
    expect(moveSpan(spans, 0, 2)).toEqual(['b', 'c', 'a']);
    expect(moveSpan(spans, 2, 0)).toEqual(['c', 'a', 'b']);
    expect(moveSpan(spans, 1, 1)).toBe(spans);
    expect(moveSpan(spans, 1, 5)).toBe(spans);
  });
});
