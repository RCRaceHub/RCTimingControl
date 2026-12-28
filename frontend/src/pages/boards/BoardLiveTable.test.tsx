import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BoardLiveTable } from './BoardLiveTable';
import { scaledRowHeight } from './boardFormat';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';

const derived = (over: Partial<NonNullable<LiveTimingRowDto['derived']>> = {}): LiveTimingRowDto['derived'] => ({
  pace: 'on', lapState: 'under', lapElapsedMs: 4_000, signalLost: false, predictedLaps: null, placesGained: null,
  close: false, closeGapMs: null, ...over,
});

const row = (position: number, over: Partial<LiveTimingRowDto> = {}): LiveTimingRowDto => ({
  entryId: position, driverName: `Driver ${position}`, carNumber: String(position), position, lapsCompleted: 4,
  lastPassingTimeMs: 100_000, lastLapMs: 10_000, bestLapMs: 9_800, avgLapMs: 10_000, overallFastestLapMs: 9_500,
  lapsDown: 0, intervalLapsDown: 0, gapToLeaderMs: position === 1 ? null : 3_000, gapToAheadMs: position === 1 ? null : 2_500,
  totalTimeMs: 40_000, derived: derived(), ...over,
});

describe('BoardLiveTable', () => {
  it('shows the gap to the car ahead as well as to the leader', () => {
    render(<BoardLiveTable rows={[row(1), row(2, { gapToAheadMs: 2_500, gapToLeaderMs: 6_000 })]} />);
    expect(screen.getByRole('columnheader', { name: 'Interval' })).toBeInTheDocument();
    expect(screen.getByText('+6.000')).toBeInTheDocument();
    expect(screen.getByText('+2.500')).toBeInTheDocument();
  });

  it('marks a car close to the one ahead only when asked to', () => {
    const rows = [row(1), row(2, { gapToAheadMs: 600, derived: derived({ closeGapMs: 600 }) }), row(3, { gapToAheadMs: 4_000, derived: derived({ closeGapMs: 4_000 }) })];
    const { container, rerender } = render(<BoardLiveTable rows={rows} closeMs={1000} />);
    expect(container.querySelectorAll('tr[data-close]')).toHaveLength(1);
    rerender(<BoardLiveTable rows={rows} />);
    expect(container.querySelectorAll('tr[data-close]')).toHaveLength(0);
  });

  it('draws a lap bar that is green, yellow or red as the server judges the lap', () => {
    const { rerender } = render(<BoardLiveTable rows={[row(1)]} showBars />);
    expect(screen.getByTestId('lap-progress')).toHaveAttribute('data-state', 'under');
    rerender(<BoardLiveTable rows={[row(1, { derived: derived({ lapState: 'at', lapElapsedMs: 10_500 }) })]} showBars />);
    expect(screen.getByTestId('lap-progress')).toHaveAttribute('data-state', 'at');
    rerender(<BoardLiveTable rows={[row(1, { derived: derived({ lapState: 'late', lapElapsedMs: 12_000 }) })]} showBars />);
    expect(screen.getByTestId('lap-progress')).toHaveAttribute('data-state', 'late');
  });

  it('leaves the bars out unless asked for', () => {
    render(<BoardLiveTable rows={[row(1)]} />);
    expect(screen.queryByTestId('lap-progress')).toBeNull();
  });

  it('shows places gained or lost against the grid only when asked to', () => {
    const rows = [
      row(1, { startPosition: 3, derived: derived({ placesGained: 2 }) }),
      row(2, { startPosition: 1, derived: derived({ placesGained: -1 }) }),
      row(3, { startPosition: 3, derived: derived({ placesGained: 0 }) }),
    ];
    const { container, rerender } = render(<BoardLiveTable rows={rows} showArrows />);
    expect(container.querySelectorAll('[data-direction="up"]')).toHaveLength(1);
    expect(container.querySelectorAll('[data-direction="down"]')).toHaveLength(1);
    expect(screen.getByLabelText('Up 2')).toBeInTheDocument();
    expect(screen.getByLabelText('Down 1')).toBeInTheDocument();
    rerender(<BoardLiveTable rows={rows} />);
    expect(container.querySelectorAll('[data-direction]')).toHaveLength(0);
  });

  it('adds a predicted laps column with the laps the server worked out', () => {
    render(<BoardLiveTable rows={[row(1, { derived: derived({ predictedLaps: 7 }) })]} predicted />);
    expect(screen.getByRole('columnheader', { name: 'Pred laps' })).toBeInTheDocument();
    expect(screen.getByText('7')).toBeInTheDocument();
  });

  it('shows a dash for predicted laps the server could not work out', () => {
    render(<BoardLiveTable rows={[row(1)]} predicted />);
    expect(screen.getByRole('columnheader', { name: 'Pred laps' })).toBeInTheDocument();
    expect(screen.queryByText('7')).toBeNull();
  });

  describe('sector columns', () => {
    const sectors = {
      sectorCount: 2,
      overallBestMs: [4_000, 5_000],
      rows: [{ entryId: 1, lapNumber: 3, lastMs: [4_000, 5_200], bestMs: [4_000, 5_100] }],
    };

    it('adds no columns for a club without split decoders', () => {
      render(<BoardLiveTable rows={[row(1)]} />);
      expect(screen.queryByRole('columnheader', { name: 'S1' })).toBeNull();
      render(<BoardLiveTable rows={[row(1)]} sectors={{ sectorCount: 0, overallBestMs: [], rows: [] }} />);
      expect(screen.queryByRole('columnheader', { name: 'S1' })).toBeNull();
    });

    it('shows each car\'s latest sectors, the fastest of anyone marked, and a dash for a car with none yet', () => {
      render(<BoardLiveTable rows={[row(1), row(2)]} sectors={sectors} />);

      expect(screen.getByRole('columnheader', { name: 'S1' })).toBeInTheDocument();
      expect(screen.getByRole('columnheader', { name: 'S2' })).toBeInTheDocument();
      const [first, second] = screen.getAllByRole('row').slice(1);
      expect(first.querySelectorAll('td[data-sector-tone]')[0]).toHaveAttribute('data-sector-tone', 'overall-best');
      expect(first.querySelectorAll('td[data-sector-tone]')[1]).toHaveAttribute('data-sector-tone', 'normal');
      expect(first).toHaveTextContent('4.000');
      expect(first).toHaveTextContent('5.200');
      // Same number of cells for the car without sector times, so no column is ragged
      expect(second.querySelectorAll('td')).toHaveLength(first.querySelectorAll('td').length);
      expect(second.querySelectorAll('td[data-sector-tone]')[0]).toHaveTextContent('—');
    });
  });

  describe('large car photos sized to the heat', () => {
    const media = new Map([[1, { carPhotoUrl: '/media/car-1.jpg' }]]) as never;

    it('puts the photo in its own column and sizes the rows to the number of cars', () => {
      const rows = Array.from({ length: 10 }, (_, i) => row(i + 1));
      render(<BoardLiveTable rows={rows} media={media} scaleImages />);
      expect(screen.getByRole('columnheader', { name: 'Photo' })).toBeInTheDocument();
      expect(screen.getByTestId('car-thumb').closest('td')).not.toBe(screen.getByText('Driver 1').closest('td'));
      expect(screen.getByRole('table', { name: 'Live timing' }).style.getPropertyValue('--row-h')).toBe(scaledRowHeight(10));
    });

    it('keeps the small photo beside the name when the experiment is off', () => {
      render(<BoardLiveTable rows={[row(1)]} media={media} />);
      expect(screen.queryByRole('columnheader', { name: 'Photo' })).toBeNull();
      expect(screen.getByTestId('car-thumb').closest('td')).toBe(screen.getByText('Driver 1').closest('td'));
    });

    it('gives fewer cars taller rows, kept between 4.5rem and 12.5rem', () => {
      expect(scaledRowHeight(10)).toBe('clamp(4.5rem, calc((100vh - 15rem) / 10), 12.5rem)');
      expect(scaledRowHeight(0)).toContain('/ 1)');
    });
  });
});
