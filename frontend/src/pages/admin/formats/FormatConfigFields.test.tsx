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

  const choose = (box: string, option: string) => {
    fireEvent.click(screen.getByRole('combobox', { name: box }));
    fireEvent.click(screen.getByRole('option', { name: option }));
  };

  it('keeps the rounds of finals when a scoring system would run the A final in legs, and says so', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={bump} onChange={onChange} />);

    choose('Scoring system', 'BRCA 1/10 off-road');

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({
      finalsRounds: 3, finalsRoundsCounted: 2, scoringSystemId: null, bestHeatsCount: 2, splitTiedPlaces: true,
    }));
    expect(onChange.mock.calls[0][0].finalLegs).toBeUndefined();
    expect(screen.getByRole('alert')).toHaveTextContent('Your 3 rounds of finals are kept');
  });

  it('takes the legs from a scoring system when finals run once, and says the A final changed', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...bump, finalsRounds: 1, finalsRoundsCounted: 0 }} onChange={onChange} />);

    choose('Scoring system', 'BRCA 1/10 off-road');

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ scoringSystemId: 2, finalLegs: 3, legsCounted: 2 }));
    expect(screen.getByRole('alert')).toHaveTextContent('from one race to 3 legs');
  });

  it('stops following the system when the legs are changed by hand', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...bump, finalsRounds: 1, finalLegs: 3, scoringSystemId: 2 }} onChange={onChange} />);

    choose('A final legs', '2');

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalLegs: 2, scoringSystemId: null }));
  });

  it('drops the legs when rounds of finals are chosen instead', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={{ ...bump, finalsRounds: 1, finalLegs: 3, legsCounted: 2, scoringSystemId: 2 }}
      onChange={onChange} />);

    choose('How are finals run?', 'Every final more than once (rounds of finals)');

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({
      finalsRounds: 2, finalLegs: 0, legsCounted: 0, scoringSystemId: null,
    }));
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

describe('FormatConfigFields rounds of finals', () => {
  const bump: BumpUpConfig = {
    type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 6, bumpSpots: 2,
    qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'FTQ', racePaddingMinutes: 2,
    staggerIntervalSeconds: 5, finalsRounds: 3, finalsRoundsCounted: 3,
  };

  beforeAll(() => {
    Element.prototype.scrollIntoView = vi.fn();
  });

  it('lowers the rounds counted when the rounds run drop below it', () => {
    const onChange = vi.fn();
    render(<FormatConfigFields value={bump} onChange={onChange} slice="finals" />);

    fireEvent.click(screen.getByRole('combobox', { name: 'Rounds of finals' }));
    fireEvent.click(screen.getByRole('option', { name: '2' }));

    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ finalsRounds: 2, finalsRoundsCounted: 2 }));
  });

  it('does not offer to count more rounds than are run', () => {
    render(<FormatConfigFields value={{ ...bump, finalsRounds: 2, finalsRoundsCounted: 0 }} onChange={vi.fn()} slice="finals" />);

    fireEvent.click(screen.getByRole('combobox', { name: 'How many count' }));

    expect(screen.getAllByRole('option').map(o => o.textContent)).toEqual(['All of them', '1', '2']);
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
