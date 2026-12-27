import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import DayPlannerPage from './DayPlannerPage';

vi.mock('@/hooks/admin/useAdminDefaults', async () => (await import('@/test/defaultsMock')).defaultsHooksMock);

const mocks = vi.hoisted(() => ({
  event: vi.fn(),
  plan: vi.fn(),
  generate: vi.fn(),
  seed: vi.fn(),
  estimate: vi.fn(),
  preview: vi.fn(),
  templates: vi.fn(),
  save: vi.fn(),
}));

vi.mock('@/hooks/admin/useAdminEvents', () => ({ useAdminEventDetail: mocks.event }));
vi.mock('@/hooks/admin/useAdminEventClasses', () => ({ useRacingClasses: () => ({ data: [{ id: 5, name: '2WD 10th' }] }) }));
vi.mock('@/hooks/admin/useAdminDayPlan', () => ({
  useDayPlan: mocks.plan,
  useSaveDayPlan: () => ({ mutate: mocks.save, isPending: false }),
  useGenerateFromPlan: () => ({ mutate: mocks.generate, isPending: false }),
  useSeedFromPractice: () => ({ mutate: mocks.seed, isPending: false }),
  useEstimateDayPlan: () => ({ mutate: mocks.estimate, isPending: false }),
  useGeneratePreview: () => ({ mutate: vi.fn(), isPending: false, isError: false, data: mocks.preview() }),
}));
vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({ useScoringSystems: () => ({ data: [] }) }));
vi.mock('@/hooks/admin/useAdminFormats', () => ({ useFormatsList: () => ({ data: mocks.templates() }) }));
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
    mocks.preview.mockReturnValue(undefined);
    mocks.templates.mockReturnValue([]);
    mocks.save.mockClear();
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

  it('starts a new span with every class in a group', () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Finals' }));
    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Finals' }));

    expect(screen.getByLabelText('2WD 10th')).toBeChecked();
  });

  it('does not prefill a second qualifying span with a class qualifying elsewhere', () => {
    renderPage();

    const timeline = screen.getByRole('group', { name: 'Day timeline' });
    fireEvent.click(screen.getAllByRole('button', { name: 'Qualifying' }).find(b => !timeline.contains(b))!);
    fireEvent.click(within(timeline).getAllByRole('button', { name: 'Qualifying' })[1]);

    expect(screen.queryByLabelText('2WD 10th')).not.toBeInTheDocument();
  });

  it('starts a new break with no groups', () => {
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Break' }));
    fireEvent.click(within(screen.getByRole('group', { name: 'Day timeline' })).getByRole('button', { name: 'Break' }));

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

  const PREVIEW = {
    runOrderExists: false,
    spans: [{ spanId: 1, groups: [{ eventClassId: 9, eventClassIds: [9], rounds: 3, startType: 'GRID', heatSizes: [2, 1],
      heats: [[{ entryId: 1, name: 'Ann Racer' }, { entryId: 2, name: 'Bob Racer' }], [{ entryId: 3, name: 'Cat Racer' }]] }] }],
    checks: [{ kind: 'NO_ENTRIES', spanId: 1, eventClassIds: [9] }],
  };

  it('shows the heats for review before making them, then sends the heat size', async () => {
    mocks.preview.mockReturnValue(PREVIEW);
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Review and generate' }));
    expect(await screen.findByText(/3 rounds of 2 heats/)).toBeInTheDocument();
    expect(screen.getByText(/2WD 10th has no confirmed driver/)).toBeInTheDocument();
    expect(mocks.generate).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Generate heats and finals' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    // Blank by default: each class uses the most cars its own format allows
    expect(mocks.generate.mock.calls[0][0]).toEqual({ maxCarsPerHeat: null, replace: false, heatLineups: [] });
  });

  it('sends the heats as the official rearranged them', async () => {
    mocks.preview.mockReturnValue(PREVIEW);
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Review and generate' }));
    fireEvent.change(await screen.findByLabelText('Move Bob Racer to'), { target: { value: '1' } });
    expect(screen.getAllByTestId('review-heat')[1]).toHaveTextContent('Bob Racer');
    fireEvent.click(screen.getByRole('button', { name: 'Generate heats and finals' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    expect(mocks.generate.mock.calls.at(-1)?.[0]).toEqual({
      maxCarsPerHeat: null, replace: false, heatLineups: [{ spanId: 1, eventClassId: 9, heats: [[1], [3, 2]] }],
    });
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

  it('sets the gap between races on a span in minutes', () => {
    renderPage();

    fireEvent.click(openQualifying());
    const gap = screen.getByLabelText('Gap between races (min)');
    expect(gap).toHaveValue(2);
    fireEvent.change(gap, { target: { value: '5' } });

    expect(screen.getByLabelText('Gap between races (min)')).toHaveValue(5);
  });

  it('unticking Auto leaves the span off Auto and says why there is nothing to apply, until the window differs', () => {
    mocks.estimate.mockImplementation((_vars, options) => options.onSuccess(ESTIMATE));
    renderPage();

    fireEvent.click(openQualifying());
    fireEvent.click(screen.getByLabelText(/Auto: keep the length up to date/));
    fireEvent.click(screen.getByLabelText(/Auto: keep the length up to date/));

    expect(screen.getByLabelText(/Auto: keep the length up to date/)).not.toBeChecked();
    expect(screen.getByLabelText('Window (min)')).toHaveValue(63);
    expect(screen.queryByRole('button', { name: 'Apply 63 min' })).not.toBeInTheDocument();
    expect(screen.getByTestId('span-estimate-matches')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Window (min)'), { target: { value: '90' } });
    fireEvent.click(screen.getByRole('button', { name: 'Apply 63 min' }));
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

  it('replaces the run order only from the review that says one exists', async () => {
    mocks.preview.mockReturnValue({ ...PREVIEW, runOrderExists: true, checks: [] });
    renderPage();

    fireEvent.click(screen.getByRole('button', { name: 'Review and generate' }));
    expect(await screen.findByText(/already has a run order/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Replace the run order' }));

    await waitFor(() => expect(mocks.generate).toHaveBeenCalled());
    expect(mocks.generate.mock.calls.at(-1)?.[0]).toEqual({ maxCarsPerHeat: null, replace: true, heatLineups: [] });
  });

  it('says which settings of a class differ from its format, and asks before saving the change back', async () => {
    mocks.event.mockReturnValue({ isLoading: false, isError: false,
      data: { id: 3, name: 'Rd 6', classes: [{ id: 9, racingClassId: 5, templateId: 2 }] } });
    mocks.templates.mockReturnValue([{ id: 2, name: 'Club bump ups', config: { ...BUMP_UP, finalsRounds: 2 } }]);
    const data = mocks.plan().data;
    mocks.plan.mockReturnValue({ isLoading: false, isError: false, data: { ...data, classFormats: { 9: BUMP_UP } } });
    renderPage();

    const summary = screen.getByRole('region', { name: 'What will run' });
    expect(summary).toHaveTextContent('Every final runs once.');
    expect(summary).toHaveTextContent('Rounds of finals: 1 (format has 2)');
    fireEvent.click(within(summary).getByRole('button', { name: 'Use the settings of Club bump ups' }));
    expect(summary).toHaveTextContent('Every final runs 2 times');
    fireEvent.click(screen.getByRole('button', { name: 'Save day plan' }));

    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('2WD 10th: Rounds of finals 1 → 2');
    expect(mocks.save).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Save changes' }));

    await waitFor(() => expect(mocks.save).toHaveBeenCalledWith(
      expect.objectContaining({ classFormats: { 9: { ...BUMP_UP, finalsRounds: 2 } } }), expect.anything()));
  });
});
