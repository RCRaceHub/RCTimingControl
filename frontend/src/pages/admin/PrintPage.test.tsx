import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';

import PrintPage from './PrintPage';

vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ canRunEvent: true }) }));
vi.mock('@/hooks/admin/useAdminEvents', () => ({
  useAdminEventsList: () => ({
    data: [
      { id: 1, name: 'Spring', eventDate: '2026-04-04', status: 'COMPLETED' },
      { id: 2, name: 'Draft day', eventDate: '2026-05-01', status: 'DRAFT' },
      { id: 3, name: 'Autumn', eventDate: '2026-10-10', status: 'IN_PROGRESS' },
    ],
    isLoading: false,
    isError: false,
  }),
}));

describe('PrintPage', () => {
  it('lists events that have raced, newest first, each with its print centre', () => {
    render(<MemoryRouter><PrintPage /></MemoryRouter>);
    expect(screen.queryByText('Draft day')).not.toBeInTheDocument();
    const links = screen.getAllByRole('link', { name: 'Print centre' });
    expect(links.map(l => l.getAttribute('href'))).toEqual(['/race-control/event/3/print', '/race-control/event/1/print']);
  });
});
