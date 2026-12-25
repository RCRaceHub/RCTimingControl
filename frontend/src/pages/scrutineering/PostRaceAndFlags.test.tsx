import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import type { PostRaceRace, ScrutineeringFlag } from '@/lib/scrutineeringApi';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn(), warning: vi.fn() } }));

const record = vi.fn();
const decide = vi.fn();
const penalise = vi.fn();
const raise = vi.fn();
const state = vi.hoisted(() => ({ flags: [] as unknown[], experiment: true }));
const postRace: PostRaceRace[] = [{
  raceId: 7, label: '4WD Heat 2',
  drivers: [{
    entryId: 11, name: 'Ann Smith', carNumber: '14', gridPosition: 1, transponders: [], cleared: false, failed: false,
    items: [{
      item: { id: 9, name: 'Weight', limitText: 'min 1588 g', applies: 'ALL', randomPercent: 10, carryOver: 'ONCE', postRace: true },
      state: 'UNCHECKED', note: null, required: true,
    }],
  }],
}];

vi.mock('@/hooks/scrutineering/useScrutineering', () => ({
  usePostRaceRaces: () => ({ data: postRace }),
  useRecordPostRaceCheck: () => ({ mutate: record, isPending: false }),
  useScrutineeringFlags: () => ({ data: state.flags }),
  useOpenRaces: () => ({ data: [] }),
  useFlagActions: () => ({
    decide: { mutate: decide, isPending: false },
    penalise: { mutate: penalise, isPending: false },
    raiseRecheck: { mutate: raise, isPending: false },
  }),
}));
vi.mock('@/hooks/useRoles', () => ({ useRoles: () => ({ canRecordChecks: true, isOfficial: true }) }));
vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: () => state.experiment }));

import { PostRaceSection } from './PostRaceSection';
import { ScrutineerFlagsSection } from './ScrutineerFlagsSection';
import { ScrutineeringFlagsPanel } from '../race-control/panels/ScrutineeringFlagsPanel';

const flag = (over: Partial<ScrutineeringFlag>): ScrutineeringFlag => ({
  id: 1, entryId: 11, driver: 'Ann Smith', raceId: null, race: null, kind: 'RECHECK', status: 'OPEN', reason: null,
  raisedAt: '2026-12-25T10:00:00Z', resolvedAt: null, resolutionNote: null, ...over,
});

describe('post-race checks and flags', () => {
  beforeEach(() => {
    record.mockReset();
    decide.mockReset();
    penalise.mockReset();
    raise.mockReset();
    state.flags = [];
    state.experiment = true;
  });

  it('records a post-race fail for the race with the note', () => {
    render(<PostRaceSection eventId={1} />);

    fireEvent.change(screen.getByLabelText('Note for a failed post-race check'), { target: { value: '1570 g' } });
    fireEvent.click(screen.getByRole('button', { name: 'Fail Weight after the race for Ann Smith' }));

    expect(record.mock.calls[0][0]).toEqual({
      entryId: 11, input: { itemId: 9, raceId: 7, result: 'FAIL', note: '1570 g' },
    });
  });

  it('lets a scrutineer clear a recheck', () => {
    state.flags = [flag({})];
    render(<ScrutineerFlagsSection eventId={1} />);

    fireEvent.click(screen.getByRole('button', { name: 'Checked, clear' }));

    expect(decide.mock.calls[0][0]).toEqual({ flagId: 1, action: 'clear' });
  });

  it('lets a referee apply a penalty for a failed post-race check', () => {
    state.flags = [flag({ id: 2, kind: 'POST_RACE', raceId: 7, race: '4WD Heat 2', reason: 'Weight (1570 g)' })];
    render(<ScrutineeringFlagsPanel eventId={1} />);

    fireEvent.click(screen.getByRole('button', { name: /Scrutineering flags/ }));
    fireEvent.change(screen.getByLabelText('Penalty amount'), { target: { value: '5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Apply penalty' }));

    expect(penalise.mock.calls[0][0]).toEqual({ flagId: 2, penaltyType: 'TIME', value: 5 });
  });

  it('shows nothing while the experiment is off', () => {
    state.experiment = false;
    const { container } = render(<ScrutineeringFlagsPanel eventId={1} />);

    expect(container).toBeEmptyDOMElement();
  });
});
