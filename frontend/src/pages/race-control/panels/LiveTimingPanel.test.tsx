import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { LiveTimingPanel } from './LiveTimingPanel';
import { NO_SECTORS, type SectorBoard } from '@/lib/sectors';

const row = (entryId: number, position: number, driverName: string) => ({
  entryId,
  driverName,
  carNumber: String(position),
  position,
  lapsCompleted: 3,
  lastPassingTimeMs: 0,
  lastLapMs: 12000,
  bestLapMs: 11900,
  avgLapMs: 12000,
  overallFastestLapMs: 11900,
  lapsDown: 0,
  intervalLapsDown: 0,
  gapToLeaderMs: position === 1 ? null : 1500,
  gapToAheadMs: position === 1 ? null : 1500,
  totalTimeMs: 36000,
  finished: false,
  timePenaltyMs: 0,
  startPosition: null,
  flyingLap: false,
});

let sectors: SectorBoard = NO_SECTORS;
let windowEnds: Record<number, number | null> = {};
let handLapEntries: number[] = [];

vi.mock('@/hooks/race-control/useLiveTiming', () => ({
  useLiveTiming: () => ({
    rows: [row(1, 1, 'Ann Racer'), row(2, 2, 'Bob Racer')].map(r => ({
      ...r,
      handLap: handLapEntries.includes(r.entryId),
      derived: windowEnds[r.entryId] === undefined ? null : {
        pace: null, lapState: null, lapElapsedMs: null, signalLost: false, predictedLaps: null, placesGained: null,
        close: false, closeGapMs: null, windowEndsMs: windowEnds[r.entryId],
      },
    })),
    wsStatus: 'connected',
    snapshotFailed: false,
  }),
}));
vi.mock('@/hooks/race-control/useSectors', () => ({ useSectors: () => sectors }));
vi.mock('@/hooks/race-control/useEliminations', () => ({ useEliminations: () => ({ shikabane: false, deadOrder: new Map(), revivals: new Map() }) }));
vi.mock('@/hooks/race-control/useDidNotStart', () => ({ useDidNotStart: () => ({ marked: new Set(), mark: {}, undo: {} }) }));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ isAdmin: false, canRunEvent: false, isOfficial: true }) }));
vi.mock('@/hooks/useRaceMedia', () => ({ useRaceMedia: () => new Map() }));
vi.mock('@/hooks/useBoardSettings', () => ({
  useBoardSettings: () => ({ closeGapMs: 0, lateMarginMs: 5000, truncateToHundredths: false, hiddenRowIcons: [] }),
}));

function renderPanel(flashEntryId: number | null = null) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <LiveTimingPanel raceId={9} status="RUNNING" flashEntryId={flashEntryId} />
    </QueryClientProvider>,
  );
}

describe('LiveTimingPanel sector columns', () => {
  it('shows no sector columns for a club with a single decoder', () => {
    sectors = NO_SECTORS;
    renderPanel();

    expect(screen.getByText('Ann Racer')).toBeInTheDocument();
    expect(screen.queryByText('S1')).not.toBeInTheDocument();
  });

  it('shows a column per sector, with a dash for a car that has no lap with every split yet', () => {
    sectors = {
      sectorCount: 3,
      overallBestMs: [4000, 4800, 6000],
      rows: [{ entryId: 1, lapNumber: 2, lastMs: [4000, 4900, 6100], bestMs: [4000, 4800, 6000] }],
    };
    renderPanel();

    expect(screen.getByText('S1')).toBeInTheDocument();
    expect(screen.getByText('S3')).toBeInTheDocument();
    expect(screen.getByText('4.000')).toBeInTheDocument();
    expect(screen.getByText('4.900')).toBeInTheDocument();
    // Bob has no sector times: his three sector cells read as a dash, not as empty cells
    const bobRow = screen.getByText('Bob Racer').closest('tr')!;
    expect(bobRow.querySelectorAll('td')).toHaveLength(screen.getByText('Ann Racer').closest('tr')!.querySelectorAll('td').length);
    expect(bobRow.textContent).toContain('—');
  });
});

describe('LiveTimingPanel stagger windows', () => {
  it('shows when each car\'s own window ends in a stagger start and nothing otherwise', () => {
    windowEnds = { 1: 300_000, 2: 319_000 };
    renderPanel();

    expect(screen.getByText('window ends 5:00')).toBeInTheDocument();
    expect(screen.getByText('window ends 5:19')).toBeInTheDocument();
  });

  it('shows no window label when the race is not staggered', () => {
    windowEnds = {};
    renderPanel();

    expect(screen.queryByText(/window ends/)).not.toBeInTheDocument();
  });
});

describe('LiveTimingPanel hand laps and link flash', () => {
  it('tags a lap counted by hand and no other', () => {
    handLapEntries = [2];
    renderPanel();

    expect(screen.getAllByText('hand')).toHaveLength(1);
    expect(screen.getByText('Bob Racer').closest('tr')).toContainElement(screen.getByText('hand'));
  });

  it('shows no tag when no lap was counted by hand', () => {
    handLapEntries = [];
    renderPanel();

    expect(screen.queryByText('hand')).not.toBeInTheDocument();
  });

  it('flashes the row of the car a transponder was just linked to', () => {
    handLapEntries = [];
    renderPanel(2);

    expect(screen.getByText('Bob Racer').closest('tr')).toHaveClass('link-flash');
    expect(screen.getByText('Ann Racer').closest('tr')).not.toHaveClass('link-flash');
  });
});

describe('LiveTimingPanel on a laptop screen', () => {
  it('keeps the driver column wide by hiding Best Lap and Leader below the 2xl breakpoint', () => {
    renderPanel();
    for (const name of ['Best Lap', 'Leader']) {
      const head = screen.getByText(name);
      expect(head.className).toContain('hidden');
      expect(head.className).toContain('2xl:table-cell');
    }
    expect(screen.getByText('Last Lap').className).not.toContain('hidden');
    const cells = screen.getAllByRole('row')[1].querySelectorAll('td');
    expect(Array.from(cells).filter((c) => c.className.includes('2xl:table-cell') && c.className.includes('hidden'))).toHaveLength(2);
  });
});
