import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { DayProgressBanner } from './DayProgressBanner';
import { behindText, clockText } from '@/lib/dayClock';
import { getDayProgress, skipDaySpan, type DayProgressDto } from '@/lib/raceControlApi';
import { createSession, startSession } from '@/lib/practiceApi';

vi.mock('@/lib/raceControlApi', () => ({ getDayProgress: vi.fn(), skipDaySpan: vi.fn() }));
vi.mock('@/lib/practiceApi', () => ({ createSession: vi.fn(), startSession: vi.fn() }));

const base: DayProgressDto = {
  planned: true,
  started: true,
  complete: false,
  dayNumber: 1,
  behindMinutes: 12,
  plannedEndMinute: 16 * 60,
  estimatedEndMinute: 16 * 60 + 12,
  raceSpans: [],
  plannedStartMinute: 540,
  actualStartMinute: 552,
  startOffsetMinutes: 12,
  estimateBasis: 'PLAN',
  spans: [
    { id: 1, name: 'Qualifying', type: 'QUALIFYING', plannedStart: 540, plannedEnd: 600, racesTotal: 10, racesFinished: 4,
      racesPending: 5, raceIds: [1, 2],
      autoAdvance: false, state: 'CURRENT', practiceSessionId: null, practiceRunning: false },
    { id: 2, name: 'Lunch', type: 'BREAK', plannedStart: 600, plannedEnd: 630, racesTotal: 0, racesFinished: 0,
      racesPending: 0, raceIds: [],
      autoAdvance: true, state: 'LATER', practiceSessionId: null, practiceRunning: false },
    { id: 3, name: 'Finals', type: 'FINALS', plannedStart: 630, plannedEnd: 720, racesTotal: 0, racesFinished: 0,
      racesPending: 0, raceIds: [],
      autoAdvance: true, state: 'LATER', practiceSessionId: null, practiceRunning: false },
  ],
};

function renderBanner(canControl = true) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter>
        <DayProgressBanner eventId={5} autoRunning={false} canControl={canControl} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('DayProgressBanner', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows the current span, the next span, how late the day is and the estimated end', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(base);
    renderBanner();

    await waitFor(() => expect(screen.getByTestId('day-progress-current')).toHaveTextContent('Qualifying'));
    expect(screen.getByTestId('day-progress-current')).toHaveTextContent('4 of 10 races');
    expect(screen.getByTestId('day-progress-current')).toHaveTextContent('planned 09:00 to 10:00');
    // The break is skipped: the next span of racing is the finals
    expect(screen.getByTestId('day-progress-next')).toHaveTextContent('Next: Finals at 10:30');
    expect(screen.getByTestId('day-progress-next')).toHaveTextContent('waits for you to confirm');
    expect(screen.getByTestId('day-progress-behind')).toHaveTextContent('12 min behind');
    expect(screen.getByTestId('day-progress-end')).toHaveTextContent('Estimated end 16:12 (plan 16:00)');
    expect(screen.getByTestId('day-progress-start')).toHaveTextContent('Started 09:12 (planned 09:00, +12 min)');
  });

  it('shows nothing when the event has no day plan', async () => {
    vi.mocked(getDayProgress).mockResolvedValue({ ...base, planned: false, spans: [] });
    renderBanner();

    await waitFor(() => expect(getDayProgress).toHaveBeenCalled());
    expect(screen.queryByTestId('day-progress')).not.toBeInTheDocument();
  });

  it('shows a retry when the progress cannot be loaded', async () => {
    vi.mocked(getDayProgress).mockRejectedValue(new Error('down'));
    renderBanner();

    expect(await screen.findByText('Could not load the day progress.')).toBeInTheDocument();
  });

  it('asks before skipping the rest of the current span', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(base);
    vi.mocked(skipDaySpan).mockResolvedValue({ abandoned: 5 });
    renderBanner();

    fireEvent.click(await screen.findByRole('button', { name: 'Skip rest of Qualifying' }));
    expect(skipDaySpan).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole('button', { name: 'Skip' }));

    await waitFor(() => expect(skipDaySpan).toHaveBeenCalledWith(5, 1));
  });

  it('offers no skip to someone who cannot run the event', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(base);
    renderBanner(false);

    await screen.findByTestId('day-progress');
    expect(screen.queryByRole('button', { name: /Skip rest/ })).not.toBeInTheDocument();
  });

  it('words the time helpers', () => {
    expect(clockText(9 * 60 + 5)).toBe('09:05');
    expect(behindText(0, true)).toBe('on time');
    expect(behindText(-7, true)).toBe('7 min ahead');
    expect(behindText(0, false)).toBe('not started');
  });

  const freePracticeFirst = (running: boolean): DayProgressDto => ({
    ...base,
    spans: [
      { id: 7, name: 'free practice', type: 'FREE_PRACTICE', plannedStart: 540, plannedEnd: 570, racesTotal: 0,
        racesFinished: 0, racesPending: 0, raceIds: [], autoAdvance: true, state: 'CURRENT',
        practiceSessionId: running ? 40 : null, practiceRunning: running },
      base.spans[0],
    ],
  });

  it('starts the open practice session from a free practice span', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(freePracticeFirst(false));
    vi.mocked(createSession).mockResolvedValue({ id: 40, status: 'IDLE' } as never);
    vi.mocked(startSession).mockResolvedValue({ id: 40 } as never);
    renderBanner();

    fireEvent.click(await screen.findByRole('button', { name: 'Start practice session' }));

    await waitFor(() => expect(startSession).toHaveBeenCalledWith(40));
    expect(createSession).toHaveBeenCalledWith(expect.objectContaining({ eventId: 5, daySpanId: 7 }));
  });

  it('links to the practice session while it is running', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(freePracticeFirst(true));
    renderBanner();

    expect(await screen.findByRole('link', { name: 'Open the practice session' }))
      .toHaveAttribute('href', '/race-control/practice/40');
    expect(screen.queryByRole('button', { name: 'Start practice session' })).not.toBeInTheDocument();
  });

  it('warns, without stopping anything, once a running free practice passes its planned end', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(freePracticeFirst(true));
    const clock = vi.spyOn(Date.prototype, 'getHours').mockReturnValue(9);
    vi.spyOn(Date.prototype, 'getMinutes').mockReturnValue(45);
    renderBanner();

    expect(await screen.findByTestId('day-progress-time-up')).toHaveTextContent('was up at 09:30');
    expect(screen.getByRole('link', { name: 'Open the practice session' })).toBeInTheDocument();
    clock.mockRestore();
    vi.restoreAllMocks();
  });

  it('shows no time-up warning before the planned end or when practice is not running', async () => {
    vi.mocked(getDayProgress).mockResolvedValue(freePracticeFirst(true));
    vi.spyOn(Date.prototype, 'getHours').mockReturnValue(9);
    vi.spyOn(Date.prototype, 'getMinutes').mockReturnValue(10);
    renderBanner();

    await screen.findByRole('link', { name: 'Open the practice session' });
    expect(screen.queryByTestId('day-progress-time-up')).not.toBeInTheDocument();
    vi.restoreAllMocks();
  });
});
