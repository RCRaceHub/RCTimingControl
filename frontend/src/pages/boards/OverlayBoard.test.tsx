import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { TOWER_ROW_REM } from './OverlayTower';
import { act, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import OverlayBoard from './OverlayBoard';
import { fmtClock, parseOverlayOptions } from './boardFormat';
import { DEFAULT_PLACEMENT } from './overlayLayout';
import type { BoardRaceDto, NowNextDto, RaceClockDto } from '@/lib/boardsApi';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

// No jsdom WebSocket: mock the STOMP hook and answer per topic.
const stompFrames: Record<string, unknown> = {};
vi.mock('@/hooks/race-control/useStomp', () => ({
  useStomp: (topic: string | null) => ({
    data: topic ? (stompFrames[topic] ?? null) : null,
    status: topic ? 'connected' : 'disconnected',
  }),
}));

vi.mock('@/lib/boardsApi', () => ({
  getBoardSectors: vi.fn(),
  getNowNext: vi.fn(),
  getBoardLiveTiming: vi.fn(),
  getRaceClock: vi.fn(),
  getForcedClose: vi.fn(),
  getRoundFastestLap: vi.fn(),
  getRaceHighlights: vi.fn(),
  getPositionHistory: vi.fn(),
  getTicker: vi.fn(),
  getSponsors: vi.fn(),
  getLiveQualifying: vi.fn(),
  getOverlayTheme: vi.fn(),
  getDefaultOverlayTheme: vi.fn(),
}));

import {
  getBoardLiveTiming,
  getBoardSectors,
  getNowNext,
  getPositionHistory,
  getRaceClock,
  getForcedClose,
  getRaceHighlights,
  getRoundFastestLap,
  getTicker,
  getSponsors,
  getLiveQualifying,
  getOverlayTheme,
  getDefaultOverlayTheme,
} from '@/lib/boardsApi';

const race: BoardRaceDto = {
  raceId: 12,
  label: 'Qualifying 1 — Stock Buggy — Heat 2',
  roundType: 'QUALIFIER',
  roundNumber: 1,
  className: 'Stock Buggy',
  heatNumber: 2,
  finalLetter: null,
  status: 'RUNNING',
};

function nowNext(currentRace: BoardRaceDto | null): NowNextDto {
  return { eventId: 7, eventName: 'Club Round 3', currentRace, nextRace: null, lastCompletedRace: null };
}

function clock(overrides: Partial<RaceClockDto> = {}): RaceClockDto {
  return {
    raceId: 12,
    status: 'RUNNING',
    elapsedMs: 75_000,
    durationMs: 300_000,
    remainingMs: 225_000,
    running: false,
    ...overrides,
  };
}

function row(position: number, driverName: string, lastLapMs: number): LiveTimingRowDto {
  return {
    entryId: position,
    driverName,
    carNumber: String(position),
    position,
    lapsCompleted: 10 - position,
    lastPassingTimeMs: 0,
    lastLapMs,
    bestLapMs: lastLapMs,
    avgLapMs: null,
    overallFastestLapMs: null,
    lapsDown: 0,
    intervalLapsDown: 0,
    gapToLeaderMs: null,
    gapToAheadMs: null,
    totalTimeMs: null,
  };
}

function renderOverlay(path = '/boards/overlay') {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter initialEntries={[path]}>
        <OverlayBoard />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(getDefaultOverlayTheme).mockResolvedValue(null);
  for (const key of Object.keys(stompFrames)) delete stompFrames[key];
  vi.mocked(getBoardLiveTiming).mockResolvedValue([
    row(1, 'Ada Lovelace', 13_870),
    row(2, 'Grace Hopper', 14_020),
    row(3, 'Walk-in Wendy', 15_400),
  ]);
  vi.mocked(getRaceClock).mockResolvedValue(clock());
  vi.mocked(getRoundFastestLap).mockResolvedValue({ lapMs: null, driverName: null });
  vi.mocked(getPositionHistory).mockResolvedValue([]);
  vi.mocked(getRaceHighlights).mockResolvedValue({ heat: { gained: null, lost: null, avg3: null, avg5: null, flying: null, consistent: null, improved: null }, round: { gained: null, lost: null, avg3: null, avg5: null, flying: null, consistent: null, improved: null } });
  vi.mocked(getTicker).mockResolvedValue({ nextRace: null, nextDrivers: [], marshals: [], currentMarshals: [], marshalsPending: false, topQualifiers: [] });
  vi.mocked(getSponsors).mockResolvedValue([]);
  vi.mocked(getLiveQualifying).mockResolvedValue({ eventId: null, eventName: null, phase: 'NONE', raceId: null, raceLabel: null, className: null, rows: [] });
});

afterEach(() => {
  vi.useRealTimers();
});

describe('OverlayBoard', () => {
  it('shows a small idle panel on a transparent page while no race is on track', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(null));
    renderOverlay();

    expect(await screen.findByText('No race on track')).toBeInTheDocument();
    expect(document.body.style.backgroundColor).toBe('transparent');
    expect(document.documentElement.style.backgroundColor).toBe('transparent');
  });

  it('shows the race, its running order, laps, last lap and time to go', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay('/boards/overlay?layout=table');

    expect(await screen.findByText('Qualifying 1 — Stock Buggy — Heat 2')).toBeInTheDocument();
    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument();
    expect(screen.getByText('13.870')).toBeInTheDocument();
    expect(await screen.findByLabelText('Race clock')).toHaveTextContent('3:45');
  });

  it('adds lap bars, a close tint and, in a final, places-gained arrows, each switchable from the address', async () => {
    // The server works these out (#966): the row carries its lap, places gained and the gap that could count as close
    const derived = { pace: 'on', lapState: 'under', lapElapsedMs: 2_000, signalLost: false, predictedLaps: null, close: true, closeGapMs: 600 } as const;
    const close = { ...row(2, 'Grace Hopper', 13_500), gapToAheadMs: 600, startPosition: 4, avgLapMs: 13_000, lastPassingTimeMs: Date.now(), derived: { ...derived, placesGained: 2 } };
    stompFrames['/topic/race/12/timing'] = [{ ...row(1, 'Ada Lovelace', 13_870), startPosition: 5, derived: { ...derived, close: false, closeGapMs: null, placesGained: 1 } }, close];
    vi.mocked(getNowNext).mockResolvedValue(nowNext({ ...race, finalLetter: 'A' }));
    const { container, unmount } = renderOverlay();

    expect(await screen.findByLabelText('Up 1')).toBeInTheDocument();
    expect(screen.getByTestId('lap-progress')).toBeInTheDocument();
    expect(container.querySelector('[role="row"][data-close]')).not.toBeNull();
    unmount();

    renderOverlay('/boards/overlay?arrows=hide&bars=hide&close=0');
    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument();
    expect(screen.queryByLabelText('Up 1')).toBeNull();
    expect(screen.queryByTestId('lap-progress')).toBeNull();
  });

  it('flashes a new lap in the colour the live timing screen uses', async () => {
    stompFrames['/topic/race/12/timing'] = [{ ...row(1, 'Grace Hopper', 13_500), overallFastestLapMs: 13_500 }];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay();

    const driver = await screen.findByText('Grace Hopper');
    expect(driver.closest('[role="row"]')).toHaveClass('bg-purple-500/40');
  });

  it('scrolls the heat\'s and the round\'s standouts, leaving out a round mark that repeats the heat\'s', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceHighlights).mockResolvedValue({
      heat: { gained: { driverName: 'Ada Lovelace', value: 3 }, lost: { driverName: 'Sam Second', value: 2 }, avg3: { driverName: 'Ada Lovelace', value: 14_100 }, avg5: null, flying: { driverName: 'Ada Lovelace', value: 1_250 }, consistent: { driverName: 'Katherine Johnson', value: 180 }, improved: { driverName: 'Sam Second', value: 2 } },
      round: { gained: { driverName: 'Ada Lovelace', value: 3 }, lost: { driverName: 'Sam Second', value: 4 }, avg3: { driverName: 'Ada Lovelace', value: 14_100 }, avg5: { driverName: 'Katherine Johnson', value: 14_300 }, flying: null, consistent: null, improved: null },
    });
    renderOverlay();

    const ticker = await screen.findByLabelText('Ticker');
    await within(ticker).findByText(/Most places gained in this heat: Ada Lovelace \(\+3\)/);
    expect(ticker).not.toHaveTextContent('Most places gained in the round');
    expect(ticker).toHaveTextContent('Most places lost in this heat: Sam Second (−2)');
    expect(ticker).toHaveTextContent('Most places lost in the round: Sam Second (−4)');
    expect(ticker).toHaveTextContent('Best 3 lap average in this heat: 14.100 · Ada Lovelace');
    expect(ticker).toHaveTextContent('Best 5 lap average in the round: 14.300 · Katherine Johnson');
    expect(ticker).toHaveTextContent('Flying lap in this heat: Ada Lovelace (1.250 under their average)');
    expect(ticker).toHaveTextContent('Most improved in this heat: Sam Second (+2 laps on their last heat)');
    expect(ticker).toHaveTextContent('Most consistent in this heat: Katherine Johnson (laps within');
  });

  it('draws with a saved theme opened by ?look=ID, ignoring other options but keeping the event', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getTicker).mockResolvedValue({
      nextRace: 'Final A', nextDrivers: ['Ada Lovelace'], marshals: [], currentMarshals: [], marshalsPending: false, topQualifiers: [],
    });
    vi.mocked(getOverlayTheme).mockResolvedValue({
      id: 5, name: 'Club', design: { separatorImage: '/storage/club.png', tickerItems: ['next', 'drivers'] }, isDefault: false,
    });
    const { container } = renderOverlay('/boards/overlay?look=5&event=7&separator=/storage/other.png');

    await screen.findByText(/On the grid/);
    await waitFor(() =>
      expect(container.querySelector('[aria-label="Ticker"] img')).toHaveAttribute('src', '/storage/club.png'));
    expect(getOverlayTheme).toHaveBeenCalledWith(5);
    expect(getNowNext).toHaveBeenCalledWith(7);
  });

  it('puts the separator image between ticker items in place of the diamond', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getTicker).mockResolvedValue({
      nextRace: 'Final A', nextDrivers: ['Ada Lovelace'], marshals: [], currentMarshals: [], marshalsPending: false, topQualifiers: [],
    });
    const { container } = renderOverlay('/boards/overlay?separator=/storage/logo.png');

    await screen.findByText(/On the grid/);
    expect(container.querySelector('[aria-label="Ticker"] img')).toHaveAttribute('src', '/storage/logo.png');
    expect(screen.getByLabelText('Ticker')).not.toHaveTextContent('◆');
  });

  it('ticker starts with the heat\'s fastest lap, then the round\'s fastest', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRoundFastestLap).mockResolvedValue({ lapMs: 12_900, driverName: 'Katherine Johnson' });
    renderOverlay();

    const ticker = await screen.findByLabelText('Race stats');
    expect(ticker).toHaveTextContent('Grace Hopper');
    expect(ticker).not.toHaveTextContent('Laps in heat');
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });
    expect(ticker).toHaveTextContent('Katherine Johnson');
  });

  it('follows the live timing the app pushes', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay();

    const rows = await screen.findAllByRole('row');
    expect(rows[0]).toHaveTextContent('Grace Hopper');
    expect(screen.queryByText('Walk-in Wendy')).not.toBeInTheDocument();
  });

  it('takes the top N, hides the class and uses the light theme from the query string', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay('/boards/overlay?top=2&class=hide&theme=light');

    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument();
    expect(screen.queryByText('Walk-in Wendy')).not.toBeInTheDocument();
    expect(screen.queryByText('Qualifying 1 — Stock Buggy — Heat 2')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Live timing overlay')).toHaveClass('bg-white/85');
  });

  it('marks a stopped race', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext({ ...race, status: 'STOPPED' }));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ status: 'STOPPED' }));
    renderOverlay();

    expect(await screen.findByText('Stopped')).toBeInTheDocument();
  });

  it('counts the clock on between updates while the race runs', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ running: true }));
    renderOverlay();

    const raceClock = await screen.findByLabelText('Race clock');
    expect(raceClock).toHaveTextContent('3:45');

    act(() => {
      vi.advanceTimersByTime(3000);
    });

    expect(raceClock).toHaveTextContent('3:42');
  });

  it('counts down the time left to finish in red once the race time is up', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ elapsedMs: 301_000, remainingMs: 0, running: true }));
    vi.mocked(getForcedClose).mockResolvedValue({ closesInMs: 42_000 });
    renderOverlay();

    expect(await screen.findByText('Time up · finish within')).toBeInTheDocument();
    const left = await screen.findByText('0:42');
    expect(left).toHaveClass('text-destructive');
  });

  it('uses the colour the overlay was given for the time left to finish', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ elapsedMs: 301_000, remainingMs: 0, running: true }));
    vi.mocked(getForcedClose).mockResolvedValue({ closesInMs: 42_000 });
    renderOverlay('/boards/overlay?overrun=ff8800');

    expect(await screen.findByText('0:42')).toHaveStyle({ color: '#ff8800' });
  });

  it('keeps the clock neutral past the race time when the race is not running', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ elapsedMs: 301_000, remainingMs: 0, running: false }));
    renderOverlay();

    expect(await screen.findByLabelText('Race clock')).toHaveTextContent('0:00');
    expect(getForcedClose).not.toHaveBeenCalled();
  });

  it('falls back to red when the overrun colour is not a colour', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ elapsedMs: 301_000, remainingMs: 0, running: true }));
    vi.mocked(getForcedClose).mockResolvedValue({ closesInMs: 42_000 });
    renderOverlay('/boards/overlay?overrun=red');

    expect(await screen.findByText('0:42')).toHaveClass('text-destructive');
  });

  it('counts up for a race with no set length', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue(clock({ durationMs: null, remainingMs: null }));
    renderOverlay();

    expect(await screen.findByLabelText('Race clock')).toHaveTextContent('1:15');
  });
});

describe('OverlayBoard timing tower', () => {
  it('stacks the rows by place, sliding each to its slot, with the gap to the car ahead', async () => {
    stompFrames['/topic/race/12/timing'] = [
      row(1, 'Grace Hopper', 13_500),
      { ...row(2, 'Ada Lovelace', 14_100), gapToAheadMs: 1_250 },
    ];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay();

    const rows = await screen.findAllByRole('row');
    // jsdom resolves rem to px at the default 16px root
    expect(rows[0]).toHaveStyle({ transform: 'translateY(0px)' });
    expect(rows[1]).toHaveStyle({ transform: `translateY(${TOWER_ROW_REM * 16}px)` });
    expect(rows[1]).toHaveTextContent('Ada Lovelace');
    expect(rows[1]).toHaveTextContent('+1.250');
  });

  it('shows each driver\'s projected qualifying place and how far it moved in a qualifying heat', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getLiveQualifying).mockResolvedValue({
      eventId: 1,
      eventName: 'Club Day',
      phase: 'LIVE',
      raceId: 12,
      raceLabel: race.label,
      className: 'Stock Buggy',
      rows: [
        { position: 3, previousPosition: 5, entryId: 1, driverName: 'Grace Hopper', carNumber: '1', points: 3, lapsCompleted: 9, bestLapMs: 13_500, live: true, waiting: false },
        { position: 4, previousPosition: 4, entryId: 2, driverName: 'Ada Lovelace', carNumber: '2', points: 4, lapsCompleted: 8, bestLapMs: 14_100, live: true, waiting: false },
      ],
    });
    renderOverlay();

    const rows = await screen.findAllByRole('row');
    await vi.waitFor(() => expect(rows[0]).toHaveTextContent('Q3▲2'));
    expect(rows[1]).toHaveTextContent('Q4');
  });

  it('ignores qualifying places that belong to another heat, and qual=hide leaves them out', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    const other = {
      eventId: 1, eventName: 'Club Day', phase: 'LIVE' as const, raceId: 99, raceLabel: 'Heat 1', className: 'Stock Buggy',
      rows: [{ position: 3, previousPosition: 5, entryId: 1, driverName: 'Grace Hopper', carNumber: '1', points: 3, lapsCompleted: 9, bestLapMs: 13_500, live: true, waiting: false }],
    };
    vi.mocked(getLiveQualifying).mockResolvedValue(other);
    const { unmount } = renderOverlay();
    const rows = await screen.findAllByRole('row');
    await vi.waitFor(() => expect(getLiveQualifying).toHaveBeenCalled());
    expect(rows[0]).not.toHaveTextContent('Q3');
    unmount();

    vi.mocked(getLiveQualifying).mockClear();
    vi.mocked(getLiveQualifying).mockResolvedValue({ ...other, raceId: 12 });
    renderOverlay('/boards/overlay?qual=hide&tqpace=hide');
    await screen.findAllByRole('row');
    expect(getLiveQualifying).not.toHaveBeenCalled();
  });

  it('draws a line under the places that move up in a final, and bump=hide leaves it out', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100), row(3, 'Alan Turing', 14_300)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext({ ...race, roundType: 'FINAL', finalLetter: 'B', bumpUpPlaces: 2 }));
    const { unmount } = renderOverlay();
    const rows = await screen.findAllByRole('row');
    expect(rows.filter((r) => r.hasAttribute('data-bump-line'))).toEqual([rows[2]]);
    unmount();

    renderOverlay('/boards/overlay?bump=hide');
    const hidden = await screen.findAllByRole('row');
    expect(hidden.some((r) => r.hasAttribute('data-bump-line'))).toBe(false);
  });

  it('tags rows with their class colour only when more than one class shows, and tags=hide leaves them out', async () => {
    const mixed = [{ ...row(1, 'Grace Hopper', 13_500), classColour: '#ff0000' }, { ...row(2, 'Ada Lovelace', 14_100), classColour: '#0000ff' }];
    stompFrames['/topic/race/12/timing'] = mixed;
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    const { container, unmount } = renderOverlay();
    await screen.findAllByRole('row');
    expect(container.querySelectorAll('[data-class-tag]')).toHaveLength(2);
    unmount();

    stompFrames['/topic/race/12/timing'] = mixed.map((r) => ({ ...r, classColour: '#ff0000' }));
    const single = renderOverlay();
    await screen.findAllByRole('row');
    expect(single.container.querySelectorAll('[data-class-tag]')).toHaveLength(0);
  });

  it('heads the tower\'s columns, with PRED only when the race is timed and QUAL only in a qualifying heat', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100)];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay();
    await screen.findAllByRole('row');
    expect(screen.getByText('DRIVER')).toBeInTheDocument();
    expect(screen.getByText('LAP')).toBeInTheDocument();
    expect(screen.getByText('INT')).toBeInTheDocument();
    expect(screen.queryByText('QUAL')).not.toBeInTheDocument();
  });

  it('keeps the tower on laps done until every car has a predicted finish, and then takes turns', async () => {
    const timed = (predictedLaps: number | null, entry: LiveTimingRowDto) =>
      ({ ...entry, derived: { ...entry.derived!, predictedLaps } });
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getRaceClock).mockResolvedValue({ raceId: 12, status: 'RUNNING', durationMs: 300_000, elapsedMs: 20_000, remainingMs: 280_000, running: true });
    stompFrames['/topic/race/12/timing'] = [timed(23, row(1, 'Grace Hopper', 13_500)), timed(null, row(2, 'Ada Lovelace', 14_100))];
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const waiting = renderOverlay('/boards/overlay?gapevery=1');
    await screen.findAllByRole('row');
    await act(() => vi.advanceTimersByTimeAsync(1_500));
    expect(screen.getByText('LAP')).toBeInTheDocument();
    expect(screen.queryByText('PRED')).not.toBeInTheDocument();
    waiting.unmount();

    stompFrames['/topic/race/12/timing'] = [timed(23, row(1, 'Grace Hopper', 13_500)), timed(22, row(2, 'Ada Lovelace', 14_100))];
    renderOverlay('/boards/overlay?gapevery=1');
    await screen.findAllByRole('row');
    await act(() => vi.advanceTimersByTimeAsync(1_500));
    expect(screen.getByText('PRED')).toBeInTheDocument();
    vi.useRealTimers();
  });

  it('adds each car\'s latest sector times to the tower only with sectors=show and split decoders', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500), row(2, 'Ada Lovelace', 14_100)];
    stompFrames['/topic/race/12/sectors'] = {
      sectorCount: 2,
      overallBestMs: [4_000, 5_000],
      rows: [{ entryId: 1, lapNumber: 2, lastMs: [4_000, 5_200], bestMs: [4_000, 5_100] }],
    };
    vi.mocked(getBoardSectors).mockResolvedValue({ sectorCount: 0, overallBestMs: [], rows: [] });
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    const off = renderOverlay();
    await screen.findAllByRole('row');
    expect(screen.queryByText('S1')).not.toBeInTheDocument();
    off.unmount();

    renderOverlay('/boards/overlay?sectors=show');
    await screen.findAllByRole('row');
    expect(screen.getByText('S1')).toBeInTheDocument();
    expect(screen.getByText('S2')).toBeInTheDocument();
    const [first, second] = screen.getAllByRole('row');
    expect(first.querySelector('[data-sector-tone="overall-best"]')).toHaveTextContent('4.000');
    expect(second.querySelectorAll('[data-sector-tone]')).toHaveLength(2);
  });

  it('leaves the tower plain with sectors=show but no split decoders', async () => {
    stompFrames['/topic/race/12/timing'] = [row(1, 'Grace Hopper', 13_500)];
    vi.mocked(getBoardSectors).mockResolvedValue({ sectorCount: 0, overallBestMs: [], rows: [] });
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay('/boards/overlay?sectors=show');
    await screen.findAllByRole('row');
    expect(screen.queryByText('S1')).not.toBeInTheDocument();
  });

  it('labels the gap column INT, and gap=leader shows the gap to the leader and labels it GAP', async () => {
    stompFrames['/topic/race/12/timing'] = [
      row(1, 'Grace Hopper', 13_500),
      { ...row(2, 'Ada Lovelace', 14_100), gapToAheadMs: 1_250, gapToLeaderMs: 3_400 },
    ];
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    const { unmount } = renderOverlay();
    const rows = await screen.findAllByRole('row');
    expect(rows[1]).toHaveTextContent('+1.250');
    expect(screen.getByText('INT')).toBeInTheDocument();
    unmount();

    renderOverlay('/boards/overlay?gap=leader');
    const leaderRows = await screen.findAllByRole('row');
    expect(leaderRows[1]).toHaveTextContent('+3.400');
    expect(screen.getByText('GAP')).toBeInTheDocument();
  });

  it('draws the old table instead with layout=table', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    renderOverlay('/boards/overlay?layout=table');

    expect(await screen.findByRole('table', { name: 'Running order' })).toBeInTheDocument();
    expect(screen.queryByText('Q1')).not.toBeInTheDocument();
  });
});

describe('OverlayBoard sponsor bar', () => {
  it('shows the event sponsors along the foot, a logo where there is one and the name where not', async () => {
    vi.mocked(getSponsors).mockResolvedValue([
      { id: 1, name: 'Acme Hobbies', logoUrl: '/storage/sponsors/1.png' },
      { id: 2, name: 'Bolt Batteries', logoUrl: null },
    ]);
    renderOverlay();

    const bar = await screen.findByLabelText('Sponsors');
    expect(within(bar).getByAltText('Acme Hobbies')).toHaveAttribute('src', '/storage/sponsors/1.png');
    expect(within(bar).getAllByText('Bolt Batteries').length).toBeGreaterThan(0);
  });

  it('scrolls the sponsors as a belt, the lap drawn twice and only the first pass read out', async () => {
    vi.mocked(getSponsors).mockResolvedValue([
      { id: 1, name: 'Acme Hobbies', logoUrl: '/storage/sponsors/1.png' },
      { id: 2, name: 'Bolt Batteries', logoUrl: null },
    ]);
    renderOverlay();

    const bar = await screen.findByLabelText('Sponsors');
    expect(bar.querySelector('.sponsor-belt')).not.toBeNull();
    // one pass is announced; its repeat in the second lap is hidden from screen readers
    expect(within(bar).getAllByAltText('Acme Hobbies')).toHaveLength(1);
    expect(bar.querySelectorAll('img')).toHaveLength(2);
  });

  it('asks for the sponsors of the theme it was opened with', async () => {
    renderOverlay('/boards/overlay?look=5&event=7');

    await screen.findByLabelText('Running order');
    expect(vi.mocked(getSponsors)).toHaveBeenCalledWith(7, 5);
  });

  it('asks for the event sponsors only when no theme is given', async () => {
    renderOverlay('/boards/overlay?event=7');

    await screen.findByLabelText('Running order');
    expect(vi.mocked(getSponsors)).toHaveBeenCalledWith(7, null);
  });

  it('opens the default theme on the plain address, with its sponsors', async () => {
    vi.mocked(getDefaultOverlayTheme).mockResolvedValue({
      id: 9, name: 'Night', design: { theme: 'light' }, isDefault: true,
    });
    renderOverlay('/boards/overlay?event=7');

    await waitFor(() => expect(vi.mocked(getSponsors)).toHaveBeenCalledWith(7, 9));
  });

  it('ignores the default theme when the address carries its own options', async () => {
    vi.mocked(getDefaultOverlayTheme).mockResolvedValue({ id: 9, name: 'Night', design: {}, isDefault: true });
    renderOverlay('/boards/overlay?top=3&event=7');

    await screen.findByLabelText('Running order');
    expect(getDefaultOverlayTheme).not.toHaveBeenCalled();
    expect(vi.mocked(getSponsors)).toHaveBeenCalledWith(7, null);
  });

  it('leaves the bar out when the event has no sponsors', async () => {
    renderOverlay();

    await screen.findByLabelText('Running order');
    expect(screen.queryByLabelText('Sponsors')).not.toBeInTheDocument();
  });
});

describe('OverlayBoard battles', () => {
  const battle = [{
    cars: [
      { entryId: 1, position: 1, driverName: 'Ada Lovelace', carNumber: '1' },
      { entryId: 2, position: 2, driverName: 'Grace Hopper', carNumber: '2' },
    ],
    links: [{ gapMs: 800, ratePerLapMs: -200, trend: 'CLOSING', gainingFast: false }],
    gainingFast: false,
  }];

  it('calls out a battle once a lap has been counted', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    stompFrames['/topic/race/12/battles'] = battle;
    renderOverlay('/boards/overlay?layout=table');

    expect(await screen.findByText(/Battle for P1/)).toBeInTheDocument();
  });

  it('keeps battles to the panel by default', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    stompFrames['/topic/race/12/battles'] = battle;
    renderOverlay();

    expect(await screen.findByText(/Battle for P1/)).toBeInTheDocument();
    expect(screen.queryByTestId('battle-row-tag')).not.toBeInTheDocument();
  });

  it.each(['tower', 'table'])('marks only the chasing car in the %s with battlestyle=rows', async (layout) => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    stompFrames['/topic/race/12/battles'] = battle;
    renderOverlay(`/boards/overlay?layout=${layout}&battlestyle=rows`);

    const tag = await screen.findByTestId('battle-row-tag');
    expect(tag).toHaveTextContent('0.8s');
    expect(tag).toHaveAttribute('data-trend', 'CLOSING');
    expect(screen.getAllByTestId('battle-row-tag')).toHaveLength(1);
    expect(screen.queryByText(/Battle for P1/)).not.toBeInTheDocument();
  });

  it('shows the panel and the row with battlestyle=both', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    stompFrames['/topic/race/12/battles'] = battle;
    renderOverlay('/boards/overlay?battlestyle=both');

    expect(await screen.findByTestId('battle-row-tag')).toBeInTheDocument();
    expect(screen.getByText(/Battle for P1/)).toBeInTheDocument();
  });

  it('shows no battle call-outs before any lap has been counted', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getBoardLiveTiming).mockResolvedValue([
      { ...row(1, 'Ada Lovelace', 0), lapsCompleted: 0 },
      { ...row(2, 'Grace Hopper', 0), lapsCompleted: 0 },
    ]);
    stompFrames['/topic/race/12/battles'] = battle;
    renderOverlay('/boards/overlay?layout=table');

    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument();
    expect(screen.queryByText(/Battle for/)).not.toBeInTheDocument();
  });
});

describe('overlay options', () => {
  it('falls back to the defaults for anything it does not recognise', () => {
    expect(parseOverlayOptions(new URLSearchParams('top=abc&theme=neon&class=yes'))).toEqual({
      eventId: null,
      overrunColour: null,
      placement: DEFAULT_PLACEMENT,
      free: {},
      top: 10,
      showClass: true,
      theme: 'dark',
      showChart: true,
      tickerItems: new Set(['next', 'drivers', 'marshals', 'tq', 'fastest', 'gain', 'loss', 'pace', 'flying', 'improved', 'steady']),
      showSponsors: true,
      layout: 'tower',
      showQualifying: true,
      showBumpLine: true,
      showTqPace: true,
      showClassTags: true,
      showHeadshots: false,
      showCarColours: false,
      showSectors: false,
      gap: 'int',
      gapEverySeconds: 6,
      separatorImage: null,
      showBars: true,
      showArrows: true,
      showPredicted: true,
      closeMs: 1000,
      showBattles: true,
      battleStyle: 'panel',
      lowerThird: 'both',
      showLegend: false,
      highContrast: false,
      rowIcons: ['flying', 'lap', 'close', 'lapped', 'penalty', 'signal'],
    });
    expect(parseOverlayOptions(new URLSearchParams('layout=table&qual=hide'))).toMatchObject({ layout: 'table', showQualifying: false });
    expect(parseOverlayOptions(new URLSearchParams('event=7&top=500')).top).toBe(40);
    expect(parseOverlayOptions(new URLSearchParams('event=7')).eventId).toBe(7);
  });

  it('reads which ticker items and whether the chart to show from the address', () => {
    expect(parseOverlayOptions(new URLSearchParams('ticker=hide')).tickerItems.size).toBe(0);
    expect([...parseOverlayOptions(new URLSearchParams('ticker=next,tq,bogus')).tickerItems]).toEqual(['next', 'tq']);
    expect(parseOverlayOptions(new URLSearchParams('chart=hide')).showChart).toBe(false);
  });

  it('formats race time as minutes and seconds', () => {
    expect(fmtClock(225_000)).toBe('3:45');
    expect(fmtClock(5_999)).toBe('0:05');
    expect(fmtClock(-1)).toBe('0:00');
  });
});

describe('OverlayBoard chart and ticker', () => {
  it('draws the position chart for the race on track unless the address hides it', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getPositionHistory).mockResolvedValue([
      { lap: 1, entryId: 1, position: 2 },
      { lap: 1, entryId: 2, position: 1 },
      { lap: 2, entryId: 1, position: 1 },
      { lap: 2, entryId: 2, position: 2 },
    ]);
    const first = renderOverlay();
    expect(await screen.findByRole('img', { name: 'Position by lap' })).toBeInTheDocument();
    first.unmount();

    renderOverlay('/boards/overlay?chart=hide');
    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument();
    expect(screen.queryByRole('img', { name: 'Position by lap' })).not.toBeInTheDocument();
  });

  it('scrolls the next race, its drivers and marshals, the top qualifier and the round\'s fastest lap', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(race));
    vi.mocked(getTicker).mockResolvedValue({
      nextRace: 'Qualifying 1 — Stock Buggy — Heat 3',
      nextDrivers: ['Ada Lovelace', 'Grace Hopper'],
      marshals: ['Walk-in Wendy'],
      currentMarshals: [],
      marshalsPending: false,
      topQualifiers: [{ className: 'Stock Buggy', driverName: 'Ada Lovelace', bestLapMs: 13_500 }],
    });
    vi.mocked(getRoundFastestLap).mockResolvedValue({ lapMs: 12_900, driverName: 'Katherine Johnson' });
    renderOverlay();

    // The ticker is read afresh each time: it is a different element once the race has loaded
    const ticker = () => screen.getByLabelText('Ticker');
    await vi.waitFor(() => expect(ticker()).toHaveTextContent('Next: Qualifying 1 — Stock Buggy — Heat 3'));
    expect(ticker()).toHaveTextContent('On the grid: Ada Lovelace, Grace Hopper');
    expect(ticker()).toHaveTextContent('Marshals: Walk-in Wendy');
    expect(ticker()).toHaveTextContent('TQ Stock Buggy: Ada Lovelace (13.500)');
    await vi.waitFor(() =>
      expect(ticker()).toHaveTextContent('Fastest lap of the round: 12.900 · Katherine Johnson'),
    );
  });

  it('keeps the ticker up between races and leaves out items the address does not name', async () => {
    vi.mocked(getNowNext).mockResolvedValue(nowNext(null));
    vi.mocked(getTicker).mockResolvedValue({
      nextRace: 'Qualifying 2 — Stock Buggy — Heat 1',
      nextDrivers: ['Ada Lovelace'],
      marshals: [],
      currentMarshals: [],
      marshalsPending: false,
      topQualifiers: [],
    });
    renderOverlay('/boards/overlay?ticker=next');

    const ticker = await screen.findByLabelText('Ticker');
    expect(ticker).toHaveTextContent('Next: Qualifying 2 — Stock Buggy — Heat 1');
    expect(ticker).not.toHaveTextContent('On the grid');
  });
});
