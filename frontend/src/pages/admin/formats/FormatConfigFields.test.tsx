import { describe, it, expect, vi, beforeAll } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { FormatConfigFields } from './FormatConfigFields';
import type { BumpUpConfig, PointsFinalsConfig } from '@/lib/adminApi';

vi.mock('@/hooks/admin/useAdminDefaults', async () => (await import('@/test/defaultsMock')).defaultsHooksMock);

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: (key: string) => key === 'rotateHeats' || key === 'firstsTieBreak' }));

vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({
  useScoringSystems: () => ({
    data: [
      { id: 2, kind: 'RACE', name: 'BRCA 1/10 off-road', builtIn: true,
        config: { type: 'BRCA', bestHeatsCount: 2, splitTiedPlaces: true, maxRaceWindowSeconds: 390,
          finalLegs: 3, legsCounted: 2, carsPerFinal: 10, fillTopFirst: true } },
    ],
  }),
}));

const base: PointsFinalsConfig = {
  type: 'POINTS_FINALS', qualifyingHeats: 3, finalsCount: 2, finalDurationMinutes: 5, heatDurationMinutes: 5,
  qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'ROUND_BY_ROUND',
  racePaddingMinutes: 2, staggerIntervalSeconds: 5,
};

describe('FormatConfigFields scoring system', () => {
  beforeAll(() => {
    // jsdom has no scrollIntoView, which the select's options call
    Element.prototype.scrollIntoView = vi.fn();
  });

  it('offers the race systems and fills the scoring options when one is picked', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={base} onChange={onChange} />);

    fireEvent.click(screen.getByRole('combobox', { name: 'Scoring system' }));
    fireEvent.click(screen.getByRole('option', { name: 'BRCA 1/10 off-road' }));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({
      scoringSystemId: 2, bestHeatsCount: 2, finalLegs: 3, legsCounted: 2, maxRaceWindowSeconds: 390,
      carsPerFinal: 10, fillTopFirst: true, splitTiedPlaces: true, brcaQualifying: true,
    }));
  });

  it('stops following the system when a scoring option is changed by hand', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...base, scoringSystemId: 2 }} onChange={onChange} />);

    const legs = screen.getByText('Legs Counted (0 = all)').parentElement!.querySelector('input')!;
    fireEvent.change(legs, { target: { value: '1' } });

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ legsCounted: 1, scoringSystemId: null }));
  });
});

describe('FormatConfigFields Bump Up A final legs', () => {
  const bump: BumpUpConfig = {
    type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 10, bumpSpots: 3,
    qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'ROUND_BY_ROUND',
    racePaddingMinutes: 2, staggerIntervalSeconds: 5, finalsRounds: 3, finalsRoundsCounted: 2,
  };

  beforeAll(() => {
    Element.prototype.scrollIntoView = vi.fn();
  });

  it('takes the legs and the leg rules from a scoring system and drops rounds of finals', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={bump} onChange={onChange} />);

    fireEvent.click(screen.getByRole('combobox', { name: 'Scoring system' }));
    fireEvent.click(screen.getByRole('option', { name: 'BRCA 1/10 off-road' }));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({
      scoringSystemId: 2, finalLegs: 3, legsCounted: 2, finalsRounds: 1, finalsRoundsCounted: 0,
    }));
  });

  it('stops following the system when the legs are changed by hand', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...bump, scoringSystemId: 2 }} onChange={onChange} />);

    const legs = screen.getByText('A Final Legs (1 = single race)').parentElement!.querySelector('input')!;
    fireEvent.change(legs, { target: { value: '2' } });

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalLegs: 2, scoringSystemId: null }));
  });
});

describe('FormatConfigFields gap between races', () => {
  const inputOf = (label: string) => screen.getByText(label).parentElement!.querySelector('input')!;

  it('has one pause for qualifying and one for the finals, 120 seconds when none was saved', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={base} onChange={onChange} />);

    expect(inputOf('Gap between qualifying races (min)')).toHaveValue(2);
    expect(inputOf('Gap between finals (min)')).toHaveValue(2);
    fireEvent.change(inputOf('Gap between finals (min)'), { target: { value: '5' } });

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalsGapSeconds: 300 }));
  });

  it('shows each pause only in its own part of the format', () => {
    const { unmount } = render(<FormatConfigFields value={base} onChange={vi.fn()} slice="qualifying" />);
    expect(screen.getByText('Gap between qualifying races (min)')).toBeInTheDocument();
    expect(screen.queryByText('Gap between finals (min)')).not.toBeInTheDocument();
    unmount();

    render(<FormatConfigFields value={base} onChange={vi.fn()} slice="finals" />);
    expect(screen.getByText('Gap between finals (min)')).toBeInTheDocument();
    expect(screen.queryByText('Gap between qualifying races (min)')).not.toBeInTheDocument();
  });

  it('has no gap for a timed format, which is one race', () => {
    render(<FormatConfigFields value={{ type: 'TIMED', durationMinutes: 5, startType: 'GRID', qualifyingType: 'ROUND_BY_ROUND', racePaddingMinutes: 0, staggerIntervalSeconds: 5 }} onChange={vi.fn()} />);

    expect(screen.queryByText('Gap between qualifying races (min)')).not.toBeInTheDocument();
    expect(screen.queryByText('Gap between finals (min)')).not.toBeInTheDocument();
  });
});

/** The number box under a label (the labels are not tied to their inputs). */
function numInput(label: string): HTMLInputElement {
  return screen.getByText(label).parentElement!.querySelector('input')!;
}

describe('FormatConfigFields rounds of finals', () => {
  const bump: BumpUpConfig = {
    type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 6, bumpSpots: 2,
    qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'FTQ', racePaddingMinutes: 2,
    staggerIntervalSeconds: 5, finalsRounds: 3, finalsRoundsCounted: 3,
  };

  it('lowers the rounds counted when the rounds run drop below it', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={bump} onChange={onChange} slice="finals" />);

    fireEvent.change(numInput('Rounds of Finals (1 to 10)'), { target: { value: '2' } });

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalsRounds: 2, finalsRoundsCounted: 2 }));
  });

  it('does not count more rounds than are run', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...bump, finalsRounds: 2, finalsRoundsCounted: 0 }} onChange={onChange} slice="finals" />);

    fireEvent.change(numInput('Rounds Counted (0 = all)'), { target: { value: '5' } });

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalsRoundsCounted: 2 }));
  });
});

describe('FormatConfigFields rotate heats', () => {
  it('ticks rotateHeats on a Points Finals format when the experiment is on', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={base} onChange={onChange} />);

    fireEvent.click(screen.getByLabelText('Rotate heats each round'));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ rotateHeats: true }));
  });

  it('ticks firstsTieBreak when its experiment is on', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={base} onChange={onChange} />);

    fireEvent.click(screen.getByLabelText('Tie on points: most 1sts, then 2nds, then fastest round'));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ firstsTieBreak: true }));
  });
});

describe('FormatConfigFields jump start rule', () => {
  beforeAll(() => {
    Element.prototype.scrollIntoView = vi.fn();
  });

  it('offers the three rules for a stagger start and saves the one picked', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={base} onChange={onChange} />);

    // The default is shown with its explanation
    expect(screen.getByText(/The early crossing is flagged but not counted/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('combobox', { name: 'If a car jump-starts' }));
    fireEvent.click(screen.getByRole('option', { name: 'Count it and penalise' }));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ jumpStartRule: 'COUNT_AND_PENALISE' }));
  });

  it('is left out when no start of the format is a stagger', () => {
    render(<FormatConfigFields
      value={{ ...base, qualifyingStartType: 'GRID', finalsStartType: 'GRID' }} onChange={vi.fn()} />);

    expect(screen.queryByRole('combobox', { name: 'If a car jump-starts' })).not.toBeInTheDocument();
  });
});
