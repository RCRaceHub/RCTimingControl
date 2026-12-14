import { describe, it, expect, vi, beforeEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import type { PracticeTimingRowDto } from '@/lib/practiceApi';

const routeCue = vi.hoisted(() => vi.fn());
vi.mock('@/lib/audioOutput', () => ({ routeCue }));

import { usePracticeSpeech } from './usePracticeSpeech';

function row(laps: number, lastLapMs = 12340): PracticeTimingRowDto {
  return {
    position: 1, transponderNumber: '1001', userId: null, racerName: 'Alex Rowe', laps, bestLapMs: lastLapMs,
    bestConsecutiveNMs: null, lastLapMs, runs: 1, isUnknown: false,
  };
}

describe('usePracticeSpeech', () => {
  beforeEach(() => {
    routeCue.mockReset();
    localStorage.clear();
  });

  it('says nothing until it is switched on', () => {
    const { rerender } = renderHook(({ rows }) => usePracticeSpeech(1, rows, true, true), {
      initialProps: { rows: [row(1)] },
    });

    rerender({ rows: [row(2)] });

    expect(routeCue).not.toHaveBeenCalled();
  });

  it('says a lap as it is completed, but not the laps already run when the table loaded', () => {
    localStorage.setItem('rc-practice-speech', JSON.stringify({ on: true, firstNames: true }));
    const { rerender } = renderHook(({ rows }) => usePracticeSpeech(1, rows, true, true), {
      initialProps: { rows: [row(5)] },
    });
    expect(routeCue).not.toHaveBeenCalled();

    rerender({ rows: [row(6, 11000)] });

    expect(routeCue).toHaveBeenCalledTimes(1);
    expect(routeCue).toHaveBeenCalledWith('practiceLaps', 1, {
      kind: 'speech', text: 'Alex, 11.00', rate: 1, staleMs: 8000,
    });
  });

  it('keeps quiet while the table is still loading', () => {
    localStorage.setItem('rc-practice-speech', JSON.stringify({ on: true, firstNames: false }));
    const { rerender } = renderHook(({ rows, ready }) => usePracticeSpeech(1, rows, true, ready), {
      initialProps: { rows: [] as PracticeTimingRowDto[], ready: false },
    });

    rerender({ rows: [row(5)], ready: true });

    expect(routeCue).not.toHaveBeenCalled();
  });

  it('does not read out a table that arrives after the page was ready with nothing', () => {
    localStorage.setItem('rc-practice-speech', JSON.stringify({ on: true, firstNames: false }));
    const { rerender } = renderHook(({ rows, ready }) => usePracticeSpeech(1, rows, true, ready), {
      initialProps: { rows: [] as PracticeTimingRowDto[], ready: true },
    });

    rerender({ rows: [], ready: false });
    rerender({ rows: [row(5)], ready: true });

    expect(routeCue).not.toHaveBeenCalled();
  });

  it('does not compare a new session with the last one', () => {
    localStorage.setItem('rc-practice-speech', JSON.stringify({ on: true, firstNames: false }));
    const { rerender } = renderHook(({ id, rows }) => usePracticeSpeech(id, rows, true, true), {
      initialProps: { id: 1, rows: [row(2)] },
    });

    rerender({ id: 2, rows: [row(7)] });

    expect(routeCue).not.toHaveBeenCalled();
  });

  it('remembers the choice in this browser', () => {
    const { result } = renderHook(() => usePracticeSpeech(1, [], true, true));

    act(() => result.current.update({ on: true }));

    expect(JSON.parse(localStorage.getItem('rc-practice-speech')!)).toEqual({ on: true, firstNames: false, rate: 1,
      busy: { on: false, fullUpTo: 3, firstUpTo: 6 } });
  });

  it('keeps the chosen speed, to one decimal place within 1 and 2, and sends it with each call', () => {
    localStorage.setItem('rc-practice-speech', JSON.stringify({ on: true, firstNames: false, rate: 1.5 }));
    const { result, rerender } = renderHook(({ rows }) => usePracticeSpeech(1, rows, true, true), {
      initialProps: { rows: [row(5)] },
    });

    act(() => result.current.update({ rate: 7 }));
    rerender({ rows: [row(6, 11000)] });

    expect(result.current.prefs.rate).toBe(2);
    expect(routeCue).toHaveBeenCalledWith('practiceLaps', 1, expect.objectContaining({ rate: 2 }));
  });

  it('steps down to the number when the track is busy, only with the busyTrack switch on', () => {
    const cars = (laps: number) => ['1001', '1002', '1003', '1004'].map((n, i) => ({
      ...row(laps), transponderNumber: n, racerName: `Driver${i} Name`, position: i + 1,
    }));
    const prefs = { on: true, firstNames: false, busy: { on: true, fullUpTo: 1, firstUpTo: 2 } };
    localStorage.setItem('rc-practice-speech', JSON.stringify(prefs));
    const { rerender } = renderHook(({ rows, busy }) => usePracticeSpeech(1, rows, true, true, busy), {
      initialProps: { rows: cars(1), busy: true },
    });

    rerender({ rows: cars(2), busy: true });

    // Four cars lapped in the last minute: more than 2, so the number only
    expect(routeCue.mock.calls[0][2].text).toBe('Number 1 0 0 1, 12.34');

    routeCue.mockReset();
    rerender({ rows: cars(3), busy: false });
    expect(routeCue.mock.calls[0][2].text).toBe('Driver0 Name, 12.34');
  });

  it('steps down within one batch when many calls come at once', () => {
    const cars = (laps: number) => ['1001', '1002', '1003', '1004', '1005', '1006'].map((n, i) => ({
      ...row(laps), transponderNumber: n, racerName: `Driver${i} Name`, position: i + 1,
    }));
    localStorage.setItem('rc-practice-speech', JSON.stringify({
      on: true, firstNames: false, busy: { on: true, fullUpTo: 40, firstUpTo: 40 },
    }));
    const { rerender } = renderHook(({ rows }) => usePracticeSpeech(1, rows, true, true, true), {
      initialProps: { rows: cars(1) },
    });

    rerender({ rows: cars(2) });

    const texts = routeCue.mock.calls.map((c) => c[2].text);
    expect(texts.slice(0, 4)).toEqual(Array(4).fill(expect.stringMatching(/^Driver\d Name,/)));
    expect(texts[4]).toMatch(/^Driver4,/);
    expect(texts[5]).toMatch(/^Driver5,/);
  });
});
