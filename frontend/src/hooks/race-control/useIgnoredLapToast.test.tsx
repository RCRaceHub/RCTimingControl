import { renderHook } from '@testing-library/react';
import { toast } from 'sonner';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useIgnoredLapToast } from './useIgnoredLapToast';
import { useStomp } from './useStomp';

vi.mock('./useStomp', () => ({ useStomp: vi.fn() }));
vi.mock('sonner', () => ({ toast: { warning: vi.fn() } }));

describe('useIgnoredLapToast', () => {
  beforeEach(() => vi.clearAllMocks());

  it('flashes up the car, the gap and the minimum', () => {
    const data = { transponderNumber: '123', driverName: 'Alex', carNumber: '4', sinceMs: 1200, minimumMs: 7000, atMs: 1 };
    vi.mocked(useStomp).mockReturnValue({ data, status: 'connected' } as ReturnType<typeof useStomp>);

    renderHook(() => useIgnoredLapToast('/topic/race/1/ignored-lap'));

    expect(toast.warning).toHaveBeenCalledWith('Lap ignored: Car 4 Alex', {
      description: '1.2 s after the last one (minimum 7.0 s)',
    });
  });

  it('does not flash the same crossing again when its topic comes back', () => {
    const data = { transponderNumber: '123', driverName: null, carNumber: null, sinceMs: 1200, minimumMs: 7000, atMs: 1 };
    let frame: typeof data | null = data;
    vi.mocked(useStomp).mockImplementation(() => ({ data: frame, status: 'connected' }) as ReturnType<typeof useStomp>);
    const { rerender } = renderHook(() => useIgnoredLapToast('/topic/race/1/ignored-lap'));

    frame = null;
    rerender();
    frame = data;
    rerender();

    expect(toast.warning).toHaveBeenCalledTimes(1);
  });
});
