import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { RaceFormatConfig } from '@/lib/adminApi';
import { ClassFormatSlices } from './ClassFormatSlices';

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: () => false }));

vi.mock('@/hooks/admin/useAdminDefaults', async () => (await import('@/test/defaultsMock')).defaultsHooksMock);

vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({ useScoringSystems: () => ({ data: [] }) }));

const timed = {
  type: 'TIMED', durationMinutes: 7, startType: 'GRID', finalsStartType: 'GRID', qualifyingType: 'FASTEST_LAP',
  racePaddingMinutes: 2, staggerIntervalSeconds: 5,
} as RaceFormatConfig;
const bump = { type: 'BUMP_UP', qualifyingHeats: 4, heatDurationMinutes: 5, gridSize: 10 } as RaceFormatConfig;

describe('ClassFormatSlices', () => {
  it('shows one editor for classes with the same format and one per class when they differ', () => {
    const { rerender } = render(
      <ClassFormatSlices slice="qualifying" classes={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
        formats={{ 1: timed, 2: timed }} readOnly={false} onChange={vi.fn()} />,
    );
    expect(screen.getAllByText(/qualifying$/i)).toHaveLength(1);
    expect(screen.getByText(/2WD · 4WD · qualifying/)).toBeInTheDocument();

    rerender(
      <ClassFormatSlices slice="qualifying" classes={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
        formats={{ 1: timed, 2: bump }} readOnly={false} onChange={vi.fn()} />,
    );
    expect(screen.getByText(/^2WD · qualifying/)).toBeInTheDocument();
    expect(screen.getByText(/^4WD · qualifying/)).toBeInTheDocument();
  });

  it('edits every class of a shared editor', () => {
    const onChange = vi.fn();
    render(
      <ClassFormatSlices slice="qualifying" classes={[{ id: 1, name: '2WD' }, { id: 2, name: '4WD' }]}
        formats={{ 1: timed, 2: timed }} readOnly={false} onChange={onChange} />,
    );

    fireEvent.change(screen.getByDisplayValue('7'), { target: { value: '9' } });

    expect(onChange).toHaveBeenCalledWith(1, expect.objectContaining({ durationMinutes: 9 }));
    expect(onChange).toHaveBeenCalledWith(2, expect.objectContaining({ durationMinutes: 9 }));
  });

  it('says so when a class has no format', () => {
    render(<ClassFormatSlices slice="finals" classes={[{ id: 1, name: '2WD' }]} formats={{}} readOnly={false} onChange={vi.fn()} />);

    expect(screen.getByText(/no race format yet/)).toBeInTheDocument();
  });
});
