import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { MeetingChecklist } from './MeetingChecklist';
import type { EventDetailDto } from '@/lib/adminApi';

vi.mock('@/hooks/admin/useAdminDayPlan', () => ({
  useDayPlan: () => ({ data: { days: [{ spans: [{}, {}] }] } }),
}));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ isAdmin: true, canRunEvent: true }) }));
vi.mock('@/lib/adminApi', async importOriginal => ({
  ...(await importOriginal<typeof import('@/lib/adminApi')>()),
  adminApi: { listEntriesForClass: vi.fn().mockResolvedValue([{ status: 'CONFIRMED' }, { status: 'WITHDRAWN' }]) },
}));

const event = { id: 5, trackId: null, classes: [{ id: 11 }] } as unknown as EventDetailDto;

describe('MeetingChecklist', () => {
  it('says what is set and what is missing, and opens the tab that fixes it', async () => {
    const onOpenTab = vi.fn();
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter><MeetingChecklist event={event} onOpenTab={onOpenTab} /></MemoryRouter>
      </QueryClientProvider>,
    );
    expect(screen.getByText('not chosen, set it below')).toBeInTheDocument();
    expect(screen.getByText('2 spans')).toBeInTheDocument();
    expect(await screen.findByText('1')).toBeInTheDocument(); // one entry counted, the withdrawn one is not
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
    expect(onOpenTab).toHaveBeenCalledWith('classes');
    expect(screen.getByRole('link', { name: 'Open planner' })).toHaveAttribute('href', '/admin/events/5/planner');
  });
});
