import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { DayProgressBanner } from './DayProgressBanner';
import { behindText, clockText } from '@/lib/dayClock';
import { getDayProgress, type DayProgressDto } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', () => ({ getDayProgress: vi.fn() }));

const base: DayProgressDto = {
  planned: true,
  started: true,
  complete: false,
  dayNumber: 1,
  behindMinutes: 12,
  plannedEndMinute: 16 * 60,
  estimatedEndMinute: 16 * 60 + 12,
  spans: [
    { id: 1, name: 'Qualifying', type: 'QUALIFYING', plannedStart: 540, plannedEnd: 600, racesTotal: 10, racesFinished: 4,
      autoAdvance: false, state: 'CURRENT' },
    { id: 2, name: 'Lunch', type: 'BREAK', plannedStart: 600, plannedEnd: 630, racesTotal: 0, racesFinished: 0,
      autoAdvance: true, state: 'LATER' },
    { id: 3, name: 'Finals', type: 'FINALS', plannedStart: 630, plannedEnd: 720, racesTotal: 0, racesFinished: 0,
      autoAdvance: true, state: 'LATER' },
  ],
};

function renderBanner() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <DayProgressBanner eventId={5} autoRunning={false} />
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
  });

  it('shows nothing when the event has no day plan or the switch is off', async () => {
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

  it('words the time helpers', () => {
    expect(clockText(9 * 60 + 5)).toBe('09:05');
    expect(behindText(0, true)).toBe('on time');
    expect(behindText(-7, true)).toBe('7 min ahead');
    expect(behindText(0, false)).toBe('not started');
  });
});
