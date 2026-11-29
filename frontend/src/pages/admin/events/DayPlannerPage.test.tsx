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
  estimate: vi.fn(),
}));

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentalSettings: mocks.experimental }));
vi.mock('@/hooks/admin/useAdminEvents', () => ({ useAdminEventDetail: mocks.event }));
vi.mock('@/hooks/admin/useAdminEventClasses', () => ({ useRacingClasses: () => ({ data: [{ id: 5, name: '2WD 10th' }] }) }));
vi.mock('@/hooks/admin/useAdminDayPlan', () => ({
  useDayPlan: mocks.plan,
  useSaveDayPlan: () => ({ mutate: vi.fn(), isPending: false }),
  useGenerateFromPlan: () => ({ mutate: mocks.generate, isPending: false }),
  useSeedFromPractice: () => ({ mutate: mocks.seed, isPending: false }),
  useEstimateDayPlan: () => ({ mutate: mocks.estimate, isPending: false }),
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

  const BUMP_UP = {
    type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 10, bumpSpots: 3,
    staggerIntervalSeconds: 5, qualifyingStartType: 'GRID', finalsStartType: 'GRID', qualifyingType: 'FASTEST_LAP',
  };

  function planWith(type: string) {
    mocks.plan.mockReturnValue({
      isLoading: false, isError: false,
      data: {
        eventId: 3, problems: [], classFormats: { 9: BUMP_UP },
        days: [{ planDate: null, startMinute: 540, spans: [
          { type, name: null, windowMinutes: 120, gapSeconds: 120, interlaced: true, autoAdvance: true, countEarlierDays: false,
            groups: [{ name: 'Group 1', rounds: 3, mixClasses: false, eventClassIds: [9], rules: null }] },
        ] }],
      },
    });
  }

  it('shows a qualifying span only the qualifying settings of the class format', () => {
    planWith('QUALIFYING');
    renderPage();

    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Qualifying' }));

    expect(screen.getByText('Qualifying Heats')).toBeInTheDocument();
    expect(screen.queryByText('Grid Size')).not.toBeInTheDocument();
  });

  it('shows a finals span only the finals settings of the class format', () => {
    planWith('FINALS');
    renderPage();

    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Finals' }));

    expect(screen.getByText('Grid Size')).toBeInTheDocument();
    expect(screen.queryByText('Qualifying Heats')).not.toBeInTheDocument();
  });

  it('shows no format settings in a seeded practice span', () => {
    planWith('SEEDED_PRACTICE');
    renderPage();

    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Seeded practice' }));

    expect(screen.queryByText('Qualifying Heats')).not.toBeInTheDocument();
    expect(screen.queryByText('Grid Size')).not.toBeInTheDocument();
  });

  it('changes a practice span between free, timed and seeded practice', () => {
    planWith('SEEDED_PRACTICE');
    renderPage();

    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Seeded practice' }));
    expect(screen.getByRole('button', { name: 'Seeded practice' })).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(screen.getByRole('button', { name: 'Timed practice' }));

    expect(screen.getByRole('button', { name: 'Timed practice' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText(/do not seed qualifying/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Free practice' }));
    expect(screen.getByText(/no heats are made/)).toBeInTheDocument();
    expect(screen.queryByLabelText('Practice heat length (min)')).not.toBeInTheDocument();
  });

  it('asks before making the heats and sends the heat size', async () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Generate heats and finals' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Generate' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    // Blank by default: each class uses the most cars its own format allows
    expect(mocks.generate.mock.calls[0][0]).toEqual({ maxCarsPerHeat: null, replace: false });
  });

  const ESTIMATE = { spans: [{ minutes: 63, gapMinutes: 6, lines: [
    { eventClassIds: [9], entries: 14, races: 9, raceMinutes: 5, minutes: 45, working: '14 entries, 3 heats a round × 3 rounds × 5 min = 45 min' }] }] };

  it('estimates a span, shows the working and applies the suggested length', () => {
    mocks.estimate.mockImplementation((_vars, options) => options.onSuccess(ESTIMATE));
    renderPage();

    fireEvent.click(openQualifying());
    fireEvent.click(screen.getByRole('button', { name: 'Estimate' }));

    expect(screen.getByText(/Suggested: 63 min/)).toBeInTheDocument();
    expect(screen.getByText(/14 entries, 3 heats a round/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Apply 63 min' }));
    expect(screen.getByLabelText('Window (min)')).toHaveValue(63);
  });

  it('has no estimate for a break or free practice', () => {
    planWith('FREE_PRACTICE');
    renderPage();

    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getAllByRole('button')[0]);

    expect(screen.queryByTestId('span-estimate')).not.toBeInTheDocument();
  });

  it('ticking Auto sets the switch and the suggested length together', () => {
    mocks.estimate.mockImplementation((_vars, options) => options.onSuccess(ESTIMATE));
    renderPage();

    fireEvent.click(openQualifying());
    fireEvent.click(screen.getByLabelText(/Auto: keep the length up to date/));

    expect(screen.getByLabelText(/Auto: keep the length up to date/)).toBeChecked();
    expect(screen.getByLabelText('Window (min)')).toHaveValue(63);
  });

  it('works an Auto span out again when the planner opens', () => {
    mocks.estimate.mockImplementation((_vars, options) => options.onSuccess(ESTIMATE));
    mocks.plan.mockReturnValue({
      isLoading: false, isError: false,
      data: {
        eventId: 3, problems: [], classFormats: { 9: BUMP_UP },
        days: [{ planDate: null, startMinute: 540, spans: [
          { type: 'QUALIFYING', name: null, windowMinutes: 120, gapSeconds: 120, interlaced: false, autoAdvance: true,
            countEarlierDays: false, autoLength: true,
            groups: [{ name: 'Group 1', rounds: 3, mixClasses: false, eventClassIds: [9], rules: null }] },
        ] }],
      },
    });
    renderPage();

    fireEvent.click(openQualifying());
    expect(screen.getByLabelText('Window (min)')).toHaveValue(63);
  });

  it('typing a length by hand takes the span off Auto', () => {
    mocks.estimate.mockImplementation((_vars, options) => options.onSuccess(ESTIMATE));
    renderPage();

    fireEvent.click(openQualifying());
    fireEvent.click(screen.getByLabelText(/Auto: keep the length up to date/));
    fireEvent.change(screen.getByLabelText('Window (min)'), { target: { value: '90' } });

    expect(screen.getByLabelText(/Auto: keep the length up to date/)).not.toBeChecked();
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
    expect(mocks.generate.mock.calls.at(-1)?.[0]).toEqual({ maxCarsPerHeat: null, replace: true });
  });

  it('says the planner is switched off when the experimental switch is off', () => {
    mocks.experimental.mockReturnValue({ isLoading: false, data: { dayPlanner: false } });
    renderPage();

    expect(screen.getByText(/switched off/)).toBeInTheDocument();
  });
});
