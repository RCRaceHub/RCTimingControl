import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('@/lib/raceControlApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/lib/raceControlApi')>()),
  getRunOrder: vi.fn(),
  getRaceEntries: vi.fn(),
  getManualTaps: vi.fn(),
  countManualLap: vi.fn(),
  undoManualLap: vi.fn(),
}));
vi.mock('@/hooks/race-control/useLiveTiming', () => ({
  useLiveTiming: () => ({ rows: [{ entryId: 1, lapsCompleted: 9 }], wsStatus: 'connected', snapshotFailed: false }),
}));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

import * as api from '@/lib/raceControlApi';
import HandCountPage from './HandCountPage';

function renderPage() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter initialEntries={['/race-control/event/5/hand-count/7']}>
        <Routes>
          <Route path="/race-control/event/:eventId/hand-count/:raceId" element={<HandCountPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const tap = {
  tapId: 1, entryId: 1, carNumber: '1', driver: 'A. Smith', outcome: 'COUNTED' as const,
  undone: false, atMs: 1, lapsAfter: 10,
};

describe('HandCountPage', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(api.getRunOrder).mockResolvedValue([
      { raceId: 7, className: '2WD Buggy', heatNumber: 2, status: 'RUNNING' } as never,
    ]);
    vi.mocked(api.getRaceEntries).mockResolvedValue([
      { entryId: 1, racerName: 'A. Smith', carNumber: '1', gridPosition: null, locked: false, previousLabel: null, previousPosition: null, previousBestLapMs: null, transponders: [] },
      { entryId: 2, racerName: 'B. Jones', carNumber: '2', gridPosition: null, locked: false, previousLabel: null, previousPosition: null, previousBestLapMs: null, transponders: [] },
    ]);
    vi.mocked(api.getManualTaps).mockResolvedValue([]);
  });

  it('showsAButtonForEachCarWithItsLaps', async () => {
    renderPage();

    expect(await screen.findByRole('button', { name: /#1.*A\. Smith · 9 laps/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /#2.*B\. Jones · 0 laps/ })).toBeInTheDocument();
  });

  it('countsALapAndConfirmsItOnTheButton', async () => {
    vi.mocked(api.countManualLap).mockResolvedValue(tap);
    renderPage();

    fireEvent.click(await screen.findByRole('button', { name: /#1/ }));

    await waitFor(() => expect(api.countManualLap).toHaveBeenCalledWith(7, 1));
    expect(await screen.findByText(/✓ lap 10/)).toBeInTheDocument();
  });

  it('tellsTheCounterWhenTheTapWasADuplicate', async () => {
    vi.mocked(api.countManualLap).mockResolvedValue({ ...tap, outcome: 'DUPLICATE' });
    renderPage();

    fireEvent.click(await screen.findByRole('button', { name: /#1/ }));

    expect(await screen.findByText(/Ignored: counted a moment ago/)).toBeInTheDocument();
  });

  it('takesBackTheLastTap', async () => {
    vi.mocked(api.undoManualLap).mockResolvedValue({ ...tap, undone: true });
    renderPage();

    fireEvent.click(await screen.findByRole('button', { name: 'Undo last tap' }));

    await waitFor(() => expect(api.undoManualLap).toHaveBeenCalledWith(7, undefined));
  });

  it('disablesTheCarButtonsWhenTheHeatIsNotRunning', async () => {
    vi.mocked(api.getRunOrder).mockResolvedValue([
      { raceId: 7, className: '2WD Buggy', heatNumber: 2, status: 'PENDING' } as never,
    ]);
    renderPage();

    expect(await screen.findByRole('button', { name: /#1/ })).toBeDisabled();
  });
});
