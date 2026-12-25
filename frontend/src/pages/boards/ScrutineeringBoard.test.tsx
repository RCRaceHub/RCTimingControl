import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';

const state = vi.hoisted(() => ({ data: undefined as unknown }));
vi.mock('@/hooks/useBoardQueries', () => ({
  useScrutineeringBoardQuery: () => ({ data: state.data, isPending: false, isError: false }),
}));
vi.mock('./BoardShell', () => ({
  BoardShell: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  BoardMessage: ({ children }: { children: React.ReactNode }) => <p>{children}</p>,
  BoardUnreachable: () => <p>unreachable</p>,
}));

import ScrutineeringBoard from './ScrutineeringBoard';

describe('ScrutineeringBoard', () => {
  it('ticks the checked drivers and shows a dash for the rest', () => {
    state.data = {
      eventId: 1, eventName: 'Club day', collecting: true,
      races: [{ label: '4WD Heat 2', status: 'PENDING', drivers: [
        { name: 'Ann Smith', carNumber: '14', checked: true },
        { name: 'Bob Jones', carNumber: '9', checked: false },
      ] }],
    };
    render(<MemoryRouter><ScrutineeringBoard /></MemoryRouter>);

    expect(screen.getAllByLabelText('Checked')).toHaveLength(1);
    expect(screen.getAllByLabelText('Not yet checked')).toHaveLength(1);
  });

  it('says so when the event does not use scrutineering', () => {
    state.data = { eventId: 1, eventName: 'Club day', collecting: false, races: [] };
    render(<MemoryRouter><ScrutineeringBoard /></MemoryRouter>);

    expect(screen.getByText('Scrutineering is not being used for this event.')).toBeInTheDocument();
  });
});
