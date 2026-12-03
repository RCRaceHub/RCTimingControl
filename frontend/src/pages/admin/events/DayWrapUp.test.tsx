import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';

import { DayWrapUp } from './DayWrapUp';

let isAdmin = true;
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ isAdmin }) }));
let keySource = 'SAVED';
let exportsList: { id: number; eventId: number; status: string; sentAt: string | null }[] = [];
vi.mock('@/hooks/admin/useResultsExports', () => ({
  useResultsExports: () => ({ data: { keySource, exports: exportsList } }),
}));

const renderIt = (status: 'IN_PROGRESS' | 'COMPLETED') =>
  render(<MemoryRouter><DayWrapUp eventId={5} status={status} /></MemoryRouter>);

describe('DayWrapUp', () => {
  it('links the print centre of the event and says what is left to complete', () => {
    isAdmin = true;
    renderIt('IN_PROGRESS');
    expect(screen.getByRole('link', { name: 'Open print centre' })).toHaveAttribute('href', '/race-control/event/5/print');
    expect(screen.getByText(/use Complete Event above/)).toBeInTheDocument();
  });

  it('shows the RaceHub line only for an admin of a connected club, with the send state', () => {
    isAdmin = true;
    keySource = 'SAVED';
    exportsList = [{ id: 1, eventId: 5, status: 'FAILED', sentAt: null }];
    const { unmount } = renderIt('COMPLETED');
    expect(screen.getByText('failed, will retry')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Backups' })).toBeInTheDocument();
    unmount();
    keySource = 'NONE';
    renderIt('COMPLETED');
    expect(screen.queryByText('Results sent to RaceHub')).not.toBeInTheDocument();
  });

  it('reads a send followed by a newer correction as queued, not sent', () => {
    isAdmin = true;
    keySource = 'SAVED';
    exportsList = [
      { id: 1, eventId: 5, status: 'SENT', sentAt: '2026-10-10T10:00:00Z' },
      { id: 2, eventId: 5, status: 'QUEUED', sentAt: null },
    ];
    renderIt('COMPLETED');
    expect(screen.getByText('queued')).toBeInTheDocument();
  });

  it('leaves out the admin lines for a race director', () => {
    isAdmin = false;
    renderIt('COMPLETED');
    expect(screen.queryByRole('link', { name: 'Backups' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open print centre' })).toBeInTheDocument();
  });
});
