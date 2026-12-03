import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { PaceIcon } from './PaceIcon';
import { RowIconsProvider } from './RowIconsContext';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

const derived = (over: Partial<NonNullable<LiveTimingRowDto['derived']>> = {}): LiveTimingRowDto['derived'] => ({
  pace: 'on', lapState: 'under', lapElapsedMs: 2_000, signalLost: false, predictedLaps: 30, placesGained: null,
  close: false, closeGapMs: null, ...over,
});

const row = (over: Partial<LiveTimingRowDto>): LiveTimingRowDto => ({
  entryId: 1, driverName: 'A', carNumber: '1', position: 2, lapsCompleted: 5, lastPassingTimeMs: Date.now(),
  lastLapMs: 10_000, bestLapMs: 9_500, avgLapMs: 10_000, overallFastestLapMs: 9_000, lapsDown: 0,
  intervalLapsDown: 0, gapToLeaderMs: 3_000, gapToAheadMs: 800, totalTimeMs: 50_000, derived: derived(), ...over,
});

describe('PaceIcon', () => {
  it('shows a thumbs up for a car running to its average', () => {
    render(<PaceIcon row={row({})} />);
    expect(screen.getByRole('img', { name: 'On pace for its predicted laps' })).toBeInTheDocument();
  });

  it('shows a thumbs down for a car slower than its average', () => {
    render(<PaceIcon row={row({ derived: derived({ pace: 'off' }) })} />);
    expect(screen.getByRole('img', { name: 'Off pace for its predicted laps' })).toBeInTheDocument();
    expect(screen.queryByRole('img', { name: 'On pace for its predicted laps' })).toBeNull();
  });

  it('shows nothing when the pace thumbs are switched off', () => {
    render(
      <RowIconsProvider shown={['flying']}>
        <PaceIcon row={row({})} />
      </RowIconsProvider>,
    );
    expect(screen.queryByRole('img')).toBeNull();
  });

  it('shows nothing for a car the server has no pace for', () => {
    const { rerender } = render(<PaceIcon row={row({ derived: derived({ pace: null }) })} />);
    expect(screen.queryByRole('img')).toBeNull();
    rerender(<PaceIcon row={row({ derived: null })} />);
    expect(screen.queryByRole('img')).toBeNull();
  });
});
