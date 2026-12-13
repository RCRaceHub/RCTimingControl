import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { DayTimingLine } from './DayTimingLine';
import type { DayProgressDto } from '@/lib/raceControlApi';

let progress: Partial<DayProgressDto> | undefined;
vi.mock('@/hooks/race-control/useDayProgress', () => ({ useDayProgress: () => ({ data: progress }) }));

describe('DayTimingLine', () => {
  it('shows the planned and actual start with the offset and the estimated finish', () => {
    progress = {
      plannedStartMinute: 540, actualStartMinute: 552, startOffsetMinutes: 12, estimatedEndMinute: 1008,
      estimateBasis: 'PLAN', complete: false,
    };
    render(<DayTimingLine eventId={1} />);
    expect(screen.getByTestId('day-timing')).toHaveTextContent('Started 09:12 (planned 09:00, +12 min) · Est. finish 16:48');
  });

  it('shows the planned start and the estimate before any race has started', () => {
    progress = {
      plannedStartMinute: 540, actualStartMinute: null, startOffsetMinutes: null, estimatedEndMinute: 990,
      estimateBasis: 'PLAN', complete: false,
    };
    render(<DayTimingLine eventId={1} />);
    expect(screen.getByTestId('day-timing')).toHaveTextContent('Starts 09:00 · Est. finish 16:30');
  });

  it('says an unplanned event is estimated from the run order', () => {
    progress = {
      plannedStartMinute: null, actualStartMinute: 600, startOffsetMinutes: null, estimatedEndMinute: 800,
      estimateBasis: 'RUN_ORDER', complete: false,
    };
    render(<DayTimingLine eventId={1} />);
    expect(screen.getByTestId('day-timing')).toHaveTextContent('Started 10:00 · Est. finish 13:20 (from the run order)');
  });

  it('shows nothing when there is nothing to say', () => {
    progress = {
      plannedStartMinute: null, actualStartMinute: null, startOffsetMinutes: null, estimatedEndMinute: 0,
      estimateBasis: 'NONE', complete: false,
    };
    render(<DayTimingLine eventId={1} />);
    expect(screen.queryByTestId('day-timing')).not.toBeInTheDocument();
  });
});
