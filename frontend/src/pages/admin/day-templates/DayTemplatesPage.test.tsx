import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import DayTemplatesPage from './DayTemplatesPage';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const state = vi.hoisted(() => ({ dayPlanner: true, canRunEvent: true, isAdmin: true }));
const save = vi.fn();
const apply = vi.fn();

vi.mock('@/hooks/useRoles', () => ({
  useRoles: () => ({ isAdmin: state.isAdmin, canRunEvent: state.canRunEvent, isOfficial: true }),
}));
vi.mock('@/hooks/admin/useAdminExperimental', () => ({
  useExperimentalSettings: () => ({ data: { dayPlanner: state.dayPlanner }, isLoading: false }),
}));
vi.mock('@/hooks/admin/useAdminEvents', () => ({
  useAdminEventsList: () => ({
    data: [{ id: 7, name: 'Winter Cup', eventDate: '2026-12-06', status: 'DRAFT', trackName: null, fromRaceHub: false }],
  }),
}));
vi.mock('@/hooks/admin/useAdminDayTemplates', () => ({
  useDayTemplates: () => ({
    isLoading: false,
    isError: false,
    refetch: vi.fn(),
    data: [{
      id: 3, name: 'Club day', description: 'Usual', dayCount: 1, spanCount: 4, groupCount: 6,
      createdAt: '', updatedAt: '', body: null,
    }],
  }),
  useSaveDayTemplate: () => ({ mutate: save, isPending: false }),
  useUpdateDayTemplate: () => ({ mutate: vi.fn(), isPending: false }),
  useDeleteDayTemplate: () => ({ mutate: vi.fn() }),
  useApplyDayTemplate: () => ({ mutate: apply, isPending: false }),
}));

describe('DayTemplatesPage', () => {
  beforeEach(() => {
    save.mockReset();
    apply.mockReset();
    state.dayPlanner = true;
    state.canRunEvent = true;
    state.isAdmin = true;
  });

  it('says the planner is switched off when the experimental switch is off', () => {
    state.dayPlanner = false;
    render(<DayTemplatesPage />);

    expect(screen.getByText(/switched off/)).toBeInTheDocument();
    expect(screen.queryByText('Club day')).not.toBeInTheDocument();
  });

  it('lists the templates with what they hold', () => {
    render(<DayTemplatesPage />);

    expect(screen.getByText('Club day')).toBeInTheDocument();
    expect(screen.getByText(/1 day, 4 spans, 6 class groups/)).toBeInTheDocument();
  });

  it('saves the chosen event with a trimmed name', async () => {
    render(<DayTemplatesPage />);
    fireEvent.change(screen.getByLabelText('Event'), { target: { value: '7' } });
    fireEvent.change(screen.getByLabelText('Template name'), { target: { value: '  Cup day ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save as template' }));

    await waitFor(() => expect(save).toHaveBeenCalledWith(
      { eventId: 7, name: 'Cup day', description: undefined, replaceExisting: undefined }, expect.anything()));
  });

  it('asks before saving over a template of the same name, then replaces it', async () => {
    render(<DayTemplatesPage />);
    fireEvent.change(screen.getByLabelText('Event'), { target: { value: '7' } });
    fireEvent.change(screen.getByLabelText('Template name'), { target: { value: 'club day' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save as template' }));
    expect(save).not.toHaveBeenCalled();

    fireEvent.click(await screen.findByRole('button', { name: 'Replace' }));

    await waitFor(() => expect(save).toHaveBeenCalledWith(
      { eventId: 7, name: 'club day', description: undefined, replaceExisting: true }, expect.anything()));
  });

  it('starts an event\'s plan from a template', async () => {
    render(<DayTemplatesPage />);
    fireEvent.click(screen.getByRole('button', { name: 'Use Club day on an event' }));
    fireEvent.change(screen.getAllByLabelText('Event').at(-1)!, { target: { value: '7' } });
    fireEvent.click(screen.getByRole('button', { name: 'Replace the plan' }));

    await waitFor(() => expect(apply).toHaveBeenCalledWith({ id: 3, eventId: 7 }, expect.anything()));
  });

  it('shows a referee the list but no way to change it', () => {
    state.canRunEvent = false;
    state.isAdmin = false;
    render(<DayTemplatesPage />);

    expect(screen.getByText('Club day')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save as template' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Delete/ })).not.toBeInTheDocument();
  });

  it('lets only an admin delete', () => {
    state.isAdmin = false;
    render(<DayTemplatesPage />);

    expect(screen.getByRole('button', { name: 'Rename Club day' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete Club day' })).not.toBeInTheDocument();
  });
});
