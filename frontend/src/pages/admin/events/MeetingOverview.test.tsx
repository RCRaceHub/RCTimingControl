import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { DayPlanDayDto, DayPlanSpanDto } from '@/lib/adminApi';
import { MeetingOverview } from './MeetingOverview';

function span(type: DayPlanSpanDto['type'], ids: number[]): DayPlanSpanDto {
  return {
    type, name: null, windowMinutes: 60, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false,
    groups: ids.length ? [{ name: 'G', rounds: 1, mixClasses: false, eventClassIds: ids, rules: null }] : [],
  } as DayPlanSpanDto;
}

const days: DayPlanDayDto[] = [
  { planDate: null, startMinute: 540, spans: [span('QUALIFYING', [1, 2]), span('FINALS', [1])] },
  { planDate: null, startMinute: 510, spans: [span('FINALS', [2])] },
];
const eventClasses = [{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }];

describe('MeetingOverview', () => {
  it('shows every day and jumps to a span when its block is clicked', () => {
    const onJump = vi.fn();
    render(<MeetingOverview days={days} eventClasses={eventClasses} activeDay={0} onJump={onJump} />);

    fireEvent.click(screen.getByRole('button', { name: 'Day 2: Finals · 4WD' }));

    expect(onJump).toHaveBeenCalledWith(1, 0);
    expect(screen.getByText(/Day 1 09:00 to 11:00/)).toBeInTheDocument();
  });

  it('shows what each class does on each day, and the days it is not racing', () => {
    const onJump = vi.fn();
    render(<MeetingOverview days={days} eventClasses={eventClasses} activeDay={0} onJump={onJump} />);

    fireEvent.click(screen.getByRole('button', { name: 'By class' }));

    expect(screen.getByRole('button', { name: '2WD, day 1: Qualifying · Finals' })).toBeInTheDocument();
    expect(screen.getByText('not racing')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '4WD, day 2: Finals' }));
    expect(onJump).toHaveBeenCalledWith(1, 0);
  });
});
