import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import DayPlannerPage from './DayPlannerPage';

const mocks = vi.hoisted(() => ({
  experimental: vi.fn(),
  event: vi.fn(),
  plan: vi.fn(),
  generate: vi.fn(),
  seed: vi.fn(),
}));

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentalSettings: mocks.experimental }));
vi.mock('@/hooks/admin/useAdminEvents', () => ({ useAdminEventDetail: mocks.event }));
vi.mock('@/hooks/admin/useAdminEventClasses', () => ({ useRacingClasses: () => ({ data: [{ id: 5, name: '2WD 10th' }] }) }));
vi.mock('@/hooks/admin/useAdminDayPlan', () => ({
  useDayPlan: mocks.plan,
  useSaveDayPlan: () => ({ mutate: vi.fn(), isPending: false }),
  useGenerateFromPlan: () => ({ mutate: mocks.generate, isPending: false }),
  useSeedFromPractice: () => ({ mutate: mocks.seed, isPending: false }),
}));
vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({ useScoringSystems: () => ({ data: [] }) }));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ canRunEvent: true }) }));

function renderPage() {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={['/admin/events/3/planner']}>
        <Routes><Route path="/admin/events/:id/planner" element={<DayPlannerPage />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function openQualifying() {
  return within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Qualifying' });
}

describe('DayPlannerPage', () => {
  beforeEach(() => {
    mocks.experimental.mockReturnValue({ isLoading: false, data: { dayPlanner: true } });
    mocks.event.mockReturnValue({ isLoading: false, isError: false, data: { id: 3, name: 'Rd 6', classes: [{ id: 9, racingClassId: 5 }] } });
    mocks.plan.mockReturnValue({
      isLoading: false, isError: false,
      data: {
        eventId: 3, problems: ['The plan has no finals span'],
        days: [{ planDate: null, startMinute: 540, spans: [
          { type: 'QUALIFYING', name: null, windowMinutes: 120, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false,
            groups: [{ name: 'Group 1', rounds: 3, mixClasses: false, eventClassIds: [9], rules: null }] },
        ] }],
      },
    });
  });

  it('shows the spans with their times, the estimated end and what is missing', () => {
    renderPage();

    expect(screen.getAllByText('Qualifying').length).toBeGreaterThan(0);
    expect(screen.getByText('Estimated end').nextElementSibling).toHaveTextContent('11:00');
    expect(screen.getByText(/The plan has no finals span/)).toBeInTheDocument();
    // The block says which class is in the span
    expect(within(screen.getByRole('group', { name: 'Day timeline' })).getByText('2WD 10th')).toBeInTheDocument();
  });

  it('opens a span in place to show its classes, and closes it again', () => {
    renderPage();

    expect(screen.queryByLabelText('2WD 10th')).not.toBeInTheDocument();
    fireEvent.click(openQualifying());
    expect(screen.getByLabelText('2WD 10th')).toBeChecked();
    fireEvent.click(screen.getByRole('button', { name: 'Close' }));
    expect(screen.queryByLabelText('2WD 10th')).not.toBeInTheDocument();
  });

  it('lets a group with no rules get a timed race to edit', () => {
    renderPage();

    fireEvent.click(openQualifying());
    expect(screen.getByText(/No rules yet/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Set the rules' }));

    expect(screen.queryByText(/No rules yet/)).not.toBeInTheDocument();
  });

  it('asks before making the heats and sends the heat size', async () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Generate heats and finals' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Generate' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    expect(mocks.generate.mock.calls[0][0]).toEqual({ maxCarsPerHeat: 10, replace: false });
  });

  it('asks before seeding qualifying from practice', async () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Seed qualifying from practice' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Seed qualifying' }));

    await waitFor(() => expect(mocks.seed).toHaveBeenCalled());
  });

  it('replaces the run order only after a confirm that says so', async () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Replace the run order' }));
    expect(await screen.findByText('Replace the run order?')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Replace' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    expect(mocks.generate.mock.calls.at(-1)?.[0]).toEqual({ maxCarsPerHeat: 10, replace: true });
  });

  it('says the planner is switched off when the experimental switch is off', () => {
    mocks.experimental.mockReturnValue({ isLoading: false, data: { dayPlanner: false } });
    renderPage();

    expect(screen.getByText(/switched off/)).toBeInTheDocument();
  });
});
