import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import FormatsPage from './FormatsPage';

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: () => false }));

vi.mock('@/hooks/admin/useAdminDefaults', async () => (await import('@/test/defaultsMock')).defaultsHooksMock);

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const create = vi.fn();
const lists = vi.hoisted(() => ({ formats: [] as unknown[], usage: undefined as unknown }));
const updateClasses = vi.fn();
vi.mock('@/hooks/admin/useAdminFormats', () => ({
  useFormatsList: () => ({ data: lists.formats, isLoading: false, isError: false, refetch: vi.fn() }),
  useCreateFormat: () => ({ mutateAsync: create }),
  useUpdateFormat: () => ({ mutateAsync: vi.fn() }),
  useFormatUsage: () => ({ data: lists.usage }),
  useUpdateClassesFromTemplate: () => ({ mutateAsync: updateClasses }),
  useFetchFormatUsage: () => ({ mutateAsync: () => Promise.resolve(lists.usage) }),
  useDeleteFormat: () => ({ mutateAsync: vi.fn() }),
}));

vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({
  useScoringSystems: () => ({ data: [] }),
}));

describe('FormatsPage', () => {
  beforeEach(() => {
    create.mockReset();
    updateClasses.mockReset();
    updateClasses.mockResolvedValue({ updated: 1, failed: [], reason: null });
    lists.formats = [];
    lists.usage = undefined;
    create.mockResolvedValue({});
  });

  it('asks for a name before creating a template', async () => {
    render(<FormatsPage />);
    fireEvent.click(screen.getAllByRole('button', { name: /Create Template/ })[0]);
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Name is required')).toBeInTheDocument();
    expect(create).not.toHaveBeenCalled();
  });

  it('creates a template with the name trimmed and the default settings', async () => {
    render(<FormatsPage />);
    fireEvent.click(screen.getAllByRole('button', { name: /Create Template/ })[0]);
    fireEvent.change(screen.getByLabelText('Template Name'), { target: { value: '  Club Timed  ' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(create).toHaveBeenCalledWith({
      name: 'Club Timed',
      config: expect.objectContaining({ type: 'TIMED', durationMinutes: 5 }),
    }));
  });

  it('starts the next new template from an empty form', async () => {
    render(<FormatsPage />);
    fireEvent.click(screen.getAllByRole('button', { name: /Create Template/ })[0]);
    fireEvent.change(screen.getByLabelText('Template Name'), { target: { value: 'Club Timed' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    fireEvent.click(screen.getAllByRole('button', { name: /Create Template/ })[0]);
    expect(screen.getByLabelText('Template Name')).toHaveValue('');
  });

  it('offers to update the classes holding a copy after a template is saved', async () => {
    lists.formats = [{ id: 2, name: 'Club bumps', config: {
      type: 'TIMED', durationMinutes: 5, startType: 'GRID', qualifyingType: 'ROUND_BY_ROUND',
      racePaddingMinutes: 0, staggerIntervalSeconds: 5,
    } }];
    const classes = [{ eventId: 1, eventClassId: 7, eventName: 'Round 6', className: '2WD', hasOverride: false, differs: true }];
    lists.usage = { events: 1, classes: 1, updatableClasses: 1, updatable: classes };
    render(<FormatsPage />);

    fireEvent.click(screen.getByRole('button', { name: /edit/i }));
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));

    const update = await screen.findByRole('button', { name: 'Update them' });
    expect(screen.getByRole('dialog')).toHaveTextContent('Round 6: 2WD');
    expect(updateClasses).not.toHaveBeenCalled();
    fireEvent.click(update);
    await waitFor(() => expect(updateClasses).toHaveBeenCalledWith(classes));
  });
});
