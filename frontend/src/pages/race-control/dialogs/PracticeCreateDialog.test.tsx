import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { PracticeCreateDialog } from './PracticeCreateDialog';

vi.mock('@/lib/practiceApi', () => ({
  createSession: vi.fn().mockResolvedValue({ id: 5, name: 'Morning practice' }),
}));

let events: Array<{ id: number; name: string; eventDate: string; status: string }> = [];
vi.mock('@/hooks/admin/useAdminEvents', () => ({
  useAdminEventsList: () => ({ data: events }),
}));

import { createSession } from '@/lib/practiceApi';

function renderDialog(props: { eventId?: number } = {}) {
  const onCreated = vi.fn();
  render(
    <QueryClientProvider client={new QueryClient()}>
      <PracticeCreateDialog open onOpenChange={vi.fn()} onCreated={onCreated} {...props} />
    </QueryClientProvider>,
  );
  fireEvent.change(screen.getByLabelText(/session name/i), { target: { value: 'Morning practice' } });
  return onCreated;
}

describe('PracticeCreateDialog', () => {
  beforeEach(() => {
    vi.mocked(createSession).mockClear();
    events = [];
  });

  it('creates the session for the event it was opened from, with no picker', async () => {
    const onCreated = renderDialog({ eventId: 7 });
    expect(screen.queryByLabelText('Event')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Create Session' }));

    await waitFor(() => expect(onCreated).toHaveBeenCalled());
    expect(createSession).toHaveBeenCalledWith({
      name: 'Morning practice',
      eventId: 7,
      bestLapN: 5,
      pauseSeconds: 180,
    });
  });

  it('preselects the one event in progress today', async () => {
    events = [
      { id: 3, name: 'Club Night', eventDate: '2026-12-13', status: 'IN_PROGRESS' },
      { id: 4, name: 'Next Month', eventDate: '2027-01-10', status: 'OPEN' },
    ];
    const onCreated = renderDialog();
    expect(screen.getByLabelText('Event')).toHaveValue('3');
    fireEvent.click(screen.getByRole('button', { name: 'Create Session' }));

    await waitFor(() => expect(onCreated).toHaveBeenCalled());
    expect(createSession).toHaveBeenCalledWith(expect.objectContaining({ eventId: 3 }));
  });

  it('leaves the event empty when two are in progress, and warns that entries are not matched', async () => {
    events = [
      { id: 3, name: 'A', eventDate: '2026-12-13', status: 'IN_PROGRESS' },
      { id: 4, name: 'B', eventDate: '2026-12-13', status: 'IN_PROGRESS' },
    ];
    const onCreated = renderDialog();
    expect(screen.getByLabelText('Event')).toHaveValue('');
    expect(screen.getByText(/entries are not matched/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Create Session' }));

    await waitFor(() => expect(onCreated).toHaveBeenCalled());
    expect(createSession).toHaveBeenCalledWith(expect.objectContaining({ eventId: undefined }));
  });

  it('creates the session for the event the official picks', async () => {
    events = [
      { id: 3, name: 'Club Night', eventDate: '2026-12-13', status: 'IN_PROGRESS' },
      { id: 4, name: 'Next Month', eventDate: '2027-01-10', status: 'OPEN' },
    ];
    const onCreated = renderDialog();
    fireEvent.change(screen.getByLabelText('Event'), { target: { value: '4' } });
    fireEvent.click(screen.getByRole('button', { name: 'Create Session' }));

    await waitFor(() => expect(onCreated).toHaveBeenCalled());
    expect(createSession).toHaveBeenCalledWith(expect.objectContaining({ eventId: 4 }));
  });
});
