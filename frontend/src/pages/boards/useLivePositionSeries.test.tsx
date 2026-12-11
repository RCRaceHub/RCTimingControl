import { describe, expect, it, vi, beforeEach } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { useLivePositionSeries } from './useLivePositionSeries';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

const getPositionHistory = vi.fn();
vi.mock('@/lib/boardsApi', () => ({ getPositionHistory: (id: number) => getPositionHistory(id) }));

function row(laps: number): LiveTimingRowDto {
  return { entryId: 7, driverName: 'Ann', position: 1, lapsCompleted: laps } as LiveTimingRowDto;
}

let client: QueryClient;

function wrapper({ children }: { children: ReactNode }) {
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}

describe('useLivePositionSeries', () => {
  beforeEach(() => {
    getPositionHistory.mockReset();
    client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  });

  it('drawsTheLapsOfTheRaceOnTrack', async () => {
    getPositionHistory.mockResolvedValue([{ entryId: 7, lap: 1, position: 1 }]);
    const { result } = renderHook(() => useLivePositionSeries(1, [row(1)]), { wrapper });
    await waitFor(() => expect(result.current).toHaveLength(1));
  });

  it('startsANewHeatWithAnEmptyChartInsteadOfThePreviousHeatsLaps', async () => {
    getPositionHistory.mockImplementation((id: number) =>
      id === 1 ? Promise.resolve([{ entryId: 7, lap: 1, position: 1 }, { entryId: 7, lap: 2, position: 1 }]) : new Promise(() => {}),
    );
    const { result, rerender } = renderHook(({ raceId, laps }) => useLivePositionSeries(raceId, [row(laps)]), {
      wrapper,
      initialProps: { raceId: 1, laps: 2 },
    });
    await waitFor(() => expect(result.current[0]?.points).toHaveLength(2));
    rerender({ raceId: 2, laps: 1 });
    expect(result.current).toEqual([]);
  });

  it('clearsTheChartWhenTheRaceIsRestartedToZeroLaps', async () => {
    getPositionHistory.mockResolvedValue([{ entryId: 7, lap: 1, position: 1 }]);
    const { result, rerender } = renderHook(({ laps }) => useLivePositionSeries(1, [row(laps)]), {
      wrapper,
      initialProps: { laps: 1 },
    });
    await waitFor(() => expect(result.current).toHaveLength(1));
    rerender({ laps: 0 });
    expect(result.current).toEqual([]);
  });
});
