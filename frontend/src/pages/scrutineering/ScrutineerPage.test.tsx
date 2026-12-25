import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { ScrutineerRace } from '@/lib/scrutineeringApi';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const mutate = vi.fn();
const roles = vi.hoisted(() => ({ canRecordChecks: true }));
const race: ScrutineerRace = {
  raceId: 7, roundId: 2, label: '4WD Heat 2', status: 'PENDING', held: false,
  drivers: [
    {
      entryId: 11, name: 'Ann Smith', carNumber: '14', gridPosition: 1, transponders: ['2222222'], cleared: false,
      failed: false,
      items: [{ item: { id: 5, name: 'Weight', limitText: 'min 1588 g', applies: 'ALL', randomPercent: 10, carryOver: 'ONCE', postRace: false }, state: 'UNCHECKED', note: null, required: true }],
    },
    {
      entryId: 12, name: 'Bob Jones', carNumber: '9', gridPosition: 2, transponders: ['3333333'], cleared: true,
      failed: false,
      items: [{ item: { id: 5, name: 'Weight', limitText: 'min 1588 g', applies: 'ALL', randomPercent: 10, carryOver: 'ONCE', postRace: false }, state: 'PASSED', note: null, required: true }],
    },
  ],
};

vi.mock('@/hooks/scrutineering/useScrutineering', () => ({
  useScrutineeringEvents: () => ({ data: [{ id: 1, name: 'Club day', holds: true }], isError: false }),
  useOpenRaces: () => ({ data: [race], isError: false }),
  useRecordCheck: () => ({ mutate, isPending: false }),
  usePostRaceRaces: () => ({ data: [] }),
  useRecordPostRaceCheck: () => ({ mutate: vi.fn(), isPending: false }),
  useScrutineeringFlags: () => ({ data: [] }),
  useFlagActions: () => ({ decide: { mutate: vi.fn(), isPending: false }, penalise: { mutate: vi.fn(), isPending: false }, raiseRecheck: { mutate: vi.fn(), isPending: false } }),
}));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => roles }));

import ScrutineerPage from './ScrutineerPage';

describe('ScrutineerPage', () => {
  beforeEach(() => {
    mutate.mockReset();
    roles.canRecordChecks = true;
  });

  it('lists the drivers of the open race with where each stands', () => {
    render(<ScrutineerPage />);

    expect(screen.getByText('Ann Smith')).toBeInTheDocument();
    expect(screen.getByText('Unchecked')).toBeInTheDocument();
    expect(screen.getByText('Checked')).toBeInTheDocument();
  });

  it('finds a driver by transponder number', () => {
    render(<ScrutineerPage />);

    fireEvent.change(screen.getByLabelText('Search by car number, name or transponder'), { target: { value: '3333' } });

    expect(screen.queryByText('Ann Smith')).toBeNull();
    expect(screen.getByText('Bob Jones')).toBeInTheDocument();
  });

  it('records a pass for the race', () => {
    render(<ScrutineerPage />);

    fireEvent.click(screen.getByRole('button', { name: 'Pass Weight for Ann Smith' }));

    expect(mutate.mock.calls[0][0]).toEqual({
      entryId: 11, input: { itemId: 5, raceId: 7, result: 'PASS', note: undefined },
    });
  });

  it('asks for a note before recording a fail', async () => {
    render(<ScrutineerPage />);

    fireEvent.click(screen.getByRole('button', { name: 'Fail Weight for Ann Smith' }));
    fireEvent.change(screen.getByLabelText('Note'), { target: { value: '1570 g' } });
    fireEvent.click(screen.getByRole('button', { name: 'Record fail' }));

    await waitFor(() => expect(mutate).toHaveBeenCalled());
    expect(mutate.mock.calls[0][0].input).toMatchObject({ result: 'FAIL', note: '1570 g' });
  });

  it('only lets a scrutineer or admin record', () => {
    roles.canRecordChecks = false;
    render(<ScrutineerPage />);

    expect(screen.getByRole('button', { name: 'Pass Weight for Ann Smith' })).toBeDisabled();
  });
});
