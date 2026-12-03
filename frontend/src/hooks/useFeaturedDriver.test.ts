import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { useFeaturedDriver } from './useFeaturedDriver';

type Frame = { raceId: number; entryId: number; source: 'director' | 'battle'; holdMs: number };
let frame: Frame | null = null;
vi.mock('@/hooks/race-control/useStomp', () => ({ useStomp: (topic: string | null) => ({ data: topic ? frame : null }) }));

const pick = (entryId: number, source: Frame['source']): Frame => ({ raceId: 3, entryId, source, holdMs: 8000 });

describe('useFeaturedDriver', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    frame = null;
  });
  afterEach(() => vi.useRealTimers());

  it('shows the car the server sends, then hides it after the time the frame names', () => {
    const { result, rerender } = renderHook(() => useFeaturedDriver(3, 'both'));
    expect(result.current).toBeNull();

    frame = pick(5, 'director');
    rerender();
    expect(result.current).toBe(5);

    act(() => void vi.advanceTimersByTime(8001));
    expect(result.current).toBeNull();
  });

  it('shows a battle car when battles may trigger it', () => {
    frame = pick(8, 'battle');
    expect(renderHook(() => useFeaturedDriver(3, 'battle')).result.current).toBe(8);
  });

  it('ignores battle picks in director-only mode and director picks in battle-only mode', () => {
    frame = pick(8, 'battle');
    expect(renderHook(() => useFeaturedDriver(3, 'director')).result.current).toBeNull();
    frame = pick(5, 'director');
    expect(renderHook(() => useFeaturedDriver(3, 'battle')).result.current).toBeNull();
  });

  it('shows nothing when switched off', () => {
    frame = pick(5, 'director');
    expect(renderHook(() => useFeaturedDriver(3, 'off')).result.current).toBeNull();
  });
});
