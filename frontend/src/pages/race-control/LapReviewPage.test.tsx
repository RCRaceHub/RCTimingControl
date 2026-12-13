import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import LapReviewPage from './LapReviewPage';
import { getLapReview, marshalAdjustment, splitLap, type LapReviewDto } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', () => ({ getLapReview: vi.fn(), splitLap: vi.fn(), marshalAdjustment: vi.fn() }));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ isAdmin: false, canRunEvent: true, isOfficial: true }) }));

const review = (roundLocked: boolean): LapReviewDto => ({
  raceId: 5,
  raceLabel: 'Buggy Q1 Heat 2',
  roundLocked,
  candidateCount: 1,
  shortLapCount: 0,
  cars: [{
    entryId: 4, driverName: 'M. Hall', carNumber: '4', lapCount: 3, bestLapMs: 20_700, marshalLapsAfterFinish: 0,
    laps: [
      { displayNumber: 1, lapNumber: 1, timeMs: 20_900, estimated: false, part: 0, flagged: false, suggestedFirstPartMs: null, medianMs: null, canSplit: true, shortLap: false, combinedMs: null },
      { displayNumber: 2, lapNumber: 2, timeMs: 41_900, estimated: false, part: 0, flagged: true, suggestedFirstPartMs: 20_950, medianMs: 20_900, canSplit: true, shortLap: false, combinedMs: null },
      { displayNumber: 3, lapNumber: 3, timeMs: 21_000, estimated: false, part: 0, flagged: false, suggestedFirstPartMs: null, medianMs: null, canSplit: true, shortLap: false, combinedMs: null },
    ],
  }],
});

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/race-control/event/1/lap-review/5']}>
        <Routes><Route path="/race-control/event/:eventId/lap-review/:raceId" element={<LapReviewPage />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('LapReviewPage', () => {
  beforeEach(() => vi.clearAllMocks());

  it('says how many laps may have been missed and shows the suggestion on the flagged lap', async () => {
    vi.mocked(getLapReview).mockResolvedValue(review(false));
    renderPage();
    expect(await screen.findByText('1 lap may have been missed.')).toBeInTheDocument();
    expect(screen.getByText(/Likely missed lap/)).toBeInTheDocument();
  });

  it('opens the split dialog for the flagged lap and sends the suggested split', async () => {
    vi.mocked(getLapReview).mockResolvedValue(review(false));
    vi.mocked(splitLap).mockResolvedValue();
    renderPage();
    const buttons = await screen.findAllByRole('button', { name: /Split…/ });
    fireEvent.click(buttons[1]);
    fireEvent.click(await screen.findByRole('button', { name: 'Split lap' }));
    await vi.waitFor(() => expect(splitLap).toHaveBeenCalledWith(5, expect.objectContaining({ entryId: 4, lapNumber: 2, firstPartMs: 20_950, unlockEarlierRound: false })));
  });

  it('tells a race director that a locked round needs an admin', async () => {
    vi.mocked(getLapReview).mockResolvedValue(review(true));
    renderPage();
    expect(await screen.findByText(/Only an admin can split a lap here/)).toBeInTheDocument();
  });

  it('flags a short lap and takes a lap off after confirming', async () => {
    const data = review(false);
    data.shortLapCount = 1;
    data.cars[0].laps[0] = { ...data.cars[0].laps[0], shortLap: true, medianMs: 12_900, combinedMs: 13_200 };
    vi.mocked(getLapReview).mockResolvedValue(data);
    vi.mocked(marshalAdjustment).mockResolvedValue();
    renderPage();

    expect(await screen.findByText('1 lap is much shorter than usual.')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Take off a lap' }));
    // The confirm dialog has its own button with the same name; it comes last
    fireEvent.click((await screen.findAllByRole('button', { name: 'Take off a lap' })).at(-1)!);

    await vi.waitFor(() => expect(marshalAdjustment).toHaveBeenCalledWith(5, { entryId: 4, lapDelta: -1 }));
  });
});
