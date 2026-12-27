import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import EventClassSection from './EventClassSection';
import type { EventClassDto } from '@/lib/adminApi';

vi.mock('@/hooks/race-control/useFinalLegsScope', () => ({ useFinalLegsScope: () => ({ data: 'A_ONLY' }) }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ isAdmin: true }) }));

const update = vi.fn();
vi.mock('@/hooks/admin/useAdminEventClasses', () => ({
  useRacingClasses: () => ({ data: [{ id: 1, name: '2WD Buggy' }] }),
  useAddEventClass: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRemoveEventClass: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdateEventClassOverrides: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdateEventClassFromTemplate: () => ({ mutateAsync: update, isPending: false }),
  useCombineClasses: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangeEventClassFormat: () => ({ mutateAsync: vi.fn(), isPending: false }),
}));
vi.mock('@/hooks/admin/useAdminFormats', () => ({
  useFormatsList: () => ({ data: [], isLoading: false, isError: false, refetch: vi.fn() }),
}));

function eventClass(over: Partial<EventClassDto>): EventClassDto {
  return {
    id: 7, eventId: 1, racingClassId: 1, templateId: 3,
    configSnapshot: { type: 'TIMED', durationMinutes: 10 } as EventClassDto['configSnapshot'],
    configOverride: null, combinedRaceGroup: null,
    templateName: 'Club timed', differsFromTemplate: true, hasRaces: false,
    ...over,
  };
}

describe('EventClassSection update from template', () => {
  beforeEach(() => {
    update.mockReset();
    update.mockResolvedValue({});
  });

  it('marks a class that differs from its template and updates it on request', async () => {
    render(<EventClassSection eventId={1} classes={[eventClass({})]} />);
    expect(screen.getByText('Differs from template')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Update from template' }));
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Update' }));

    await waitFor(() => expect(update).toHaveBeenCalledWith({ classId: 7, keepOverrides: true }));
  });

  it('disables the update once races exist for the class', () => {
    render(<EventClassSection eventId={1} classes={[eventClass({ hasRaces: true })]} />);
    expect(screen.getByRole('button', { name: 'Update from template' })).toBeDisabled();
  });
});
