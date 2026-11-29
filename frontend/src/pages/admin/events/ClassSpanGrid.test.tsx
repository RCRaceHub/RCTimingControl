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
    expect(screen.getByText('Needs a group', { selector: 'div' })).toBeInTheDocument();
  });

  it('puts a class into the chosen group', () => {
    const onChangeSpan = vi.fn();
    render(<ClassSpanGrid spans={[qualifying]} eventClasses={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
      readOnly={false} onChangeSpan={onChangeSpan} />);
    fireEvent.change(screen.getByLabelText('4WD in Qualifying'), { target: { value: '0' } });
    expect(onChangeSpan.mock.calls[0][0]).toBe(0);
    expect(onChangeSpan.mock.calls[0][1].groups[0].eventClassIds).toEqual([1, 2]);
  });
});
