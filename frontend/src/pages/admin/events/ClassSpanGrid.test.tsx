import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { DayPlanSpanDto } from '@/lib/adminApi';
import { ClassSpanGrid } from './ClassSpanGrid';

const qualifying: DayPlanSpanDto = {
  type: 'QUALIFYING', name: null, windowMinutes: 60, gapSeconds: 120, interlaced: true, autoAdvance: true,
  countEarlierDays: false,
  groups: [{ name: 'Buggies', rounds: 3, mixClasses: false, eventClassIds: [1], rules: null }],
};

describe('ClassSpanGrid', () => {
  it('flags a class that a qualifying span leaves out', () => {
    render(<ClassSpanGrid spans={[qualifying]} eventClasses={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
      readOnly={false} onChangeSpan={() => {}} />);
    expect(screen.getByText('Needs a group (in no qualifying span on any day)')).toBeInTheDocument();
  });

  it('does not flag a class that qualifies on another day', () => {
    const dayTwo = { ...qualifying, groups: [{ ...qualifying.groups[0], eventClassIds: [2] }] };
    render(<ClassSpanGrid spans={[qualifying]} planSpans={[qualifying, dayTwo]}
      eventClasses={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]} readOnly={false} onChangeSpan={() => {}} />);
    expect(screen.queryByText(/Needs a group/)).not.toBeInTheDocument();
  });

  it('puts a class into the chosen group', () => {
    const onChangeSpan = vi.fn();
    render(<ClassSpanGrid spans={[qualifying]} eventClasses={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
      readOnly={false} onChangeSpan={onChangeSpan} />);
    fireEvent.change(screen.getByLabelText('4WD in Qualifying (span 1)'), { target: { value: '0' } });
    expect(onChangeSpan).toHaveBeenCalledWith(0, {
      groups: [expect.objectContaining({ eventClassIds: [1, 2] })],
    });
  });

  it('tells two spans of one type apart', () => {
    render(<ClassSpanGrid spans={[qualifying, qualifying]} eventClasses={[{ id: 1, name: '2WD' }]}
      readOnly={false} onChangeSpan={() => {}} />);
    expect(screen.getByLabelText('2WD in Qualifying (span 1)')).toBeInTheDocument();
    expect(screen.getByLabelText('2WD in Qualifying (span 2)')).toBeInTheDocument();
  });

  it('cannot be changed when read only, and says a span with no groups needs one', () => {
    render(<ClassSpanGrid spans={[{ ...qualifying, groups: [] }]} eventClasses={[{ id: 1, name: '2WD' }]}
      readOnly onChangeSpan={() => {}} />);
    expect(screen.getByLabelText('2WD in Qualifying (span 1)')).toBeDisabled();
    expect(screen.getByText('Add a group to this span')).toBeInTheDocument();
  });
});
