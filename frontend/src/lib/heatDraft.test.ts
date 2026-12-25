import { describe, it, expect } from 'vitest';
import type { RaceEntryDto } from '@/lib/raceControlApi';
import {
  clashCount, heatClashes, heatDraftReducer, newHeatDraft, planBalance, previousText, refusal, sizes, type HeatLayout,
} from './heatDraft';

const card = (entryId: number, place: number, extra: Partial<RaceEntryDto> = {}): RaceEntryDto => ({
  entryId, racerName: `Driver ${entryId}`, carNumber: String(place), gridPosition: place, locked: false,
  previousLabel: null, previousPosition: null, previousBestLapMs: null, transponders: [], ...extra,
});

const layout = (): HeatLayout => ({
  1: [card(11, 1), card(12, 2), card(13, 3)],
  2: [card(21, 1)],
});

describe('heatDraftReducer', () => {
  it('moves a driver to the back of another heat and renumbers both heats', () => {
    const next = heatDraftReducer(newHeatDraft(layout()),
      { type: 'moveHeat', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: true });

    expect(next.layout[1].map(c => [c.entryId, c.gridPosition, c.carNumber])).toEqual([[12, 1, '1'], [13, 2, '2']]);
    expect(next.layout[2].map(c => [c.entryId, c.gridPosition])).toEqual([[21, 1], [11, 2]]);
    expect(next.steps).toEqual([{ kind: 'MOVE_HEAT', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: true }]);
    expect(sizes(next.layout, [1, 2])).toBe('2/2');
  });

  it('puts a driver on another grid place in the same heat', () => {
    const next = heatDraftReducer(newHeatDraft(layout()),
      { type: 'moveGrid', raceId: 1, entryId: 13, targetPosition: 1, allRounds: false });

    expect(next.layout[1].map(c => c.entryId)).toEqual([13, 11, 12]);
    expect(next.layout[1].map(c => c.carNumber)).toEqual(['1', '2', '3']);
    expect(next.steps).toHaveLength(1);
  });

  it('ignores a grid move that changes nothing, or would move a locked driver', () => {
    const base = newHeatDraft(layout());
    expect(heatDraftReducer(base, { type: 'moveGrid', raceId: 1, entryId: 11, targetPosition: 1, allRounds: false }))
      .toBe(base);
    const locked = newHeatDraft({ 1: [card(11, 1, { locked: true }), card(12, 2), card(13, 3)] });
    expect(heatDraftReducer(locked, { type: 'moveGrid', raceId: 1, entryId: 13, targetPosition: 1, allRounds: false }))
      .toBe(locked);
  });

  it('undoes, redoes and discards staged changes', () => {
    let state = newHeatDraft(layout());
    state = heatDraftReducer(state, { type: 'moveHeat', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: false });
    state = heatDraftReducer(state, { type: 'moveGrid', raceId: 1, entryId: 13, targetPosition: 1, allRounds: false });
    expect(state.steps).toHaveLength(2);

    state = heatDraftReducer(state, { type: 'undo' });
    expect(state.steps).toHaveLength(1);
    expect(state.layout[1].map(c => c.entryId)).toEqual([12, 13]);

    state = heatDraftReducer(state, { type: 'redo' });
    expect(state.steps).toHaveLength(2);
    expect(state.layout[1].map(c => c.entryId)).toEqual([13, 12]);

    state = heatDraftReducer(state, { type: 'discard' });
    expect(state.steps).toHaveLength(0);
    expect(state.layout).toEqual(layout());
  });

  it('a new change after an undo drops what could have been redone', () => {
    let state = newHeatDraft(layout());
    state = heatDraftReducer(state, { type: 'moveHeat', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: false });
    state = heatDraftReducer(state, { type: 'undo' });
    state = heatDraftReducer(state, { type: 'moveGrid', raceId: 1, entryId: 13, targetPosition: 1, allRounds: false });
    expect(state.future).toHaveLength(0);
  });

  it('keeps staged changes when fresh server data arrives, and takes it when nothing is staged', () => {
    const staged = heatDraftReducer(newHeatDraft(layout()),
      { type: 'moveHeat', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: false });
    const reloaded = heatDraftReducer(staged, { type: 'load', layout: layout() });
    expect(reloaded.layout).toBe(staged.layout);
    expect(reloaded.steps).toBe(staged.steps);

    expect(heatDraftReducer(staged, { type: 'load', layout: layout() }).base).toEqual(layout());
    const fresh = { 1: [card(99, 1)], 2: [] };
    expect(heatDraftReducer(newHeatDraft(layout()), { type: 'load', layout: fresh }).layout).toBe(fresh);
  });
});

describe('refusal', () => {
  it('refuses locked drivers and heats, a shift of a locked driver and emptying a heat', () => {
    const l: HeatLayout = { 1: [card(11, 1), card(12, 2, { locked: true })], 2: [card(21, 1)] };
    expect(refusal(l, new Set(), 1, 12, 2)).toMatch(/locked in place/);
    expect(refusal(l, new Set([2]), 1, 11, 2)).toMatch(/heat is locked/);
    expect(refusal(l, new Set(), 1, 11, 2)).toMatch(/shift a locked driver/);
    expect(refusal(l, new Set(), 2, 21, 1)).toMatch(/only driver/);
    expect(refusal({ 1: [card(11, 1), card(12, 2)], 2: [card(21, 1)] }, new Set(), 1, 12, 2)).toBeNull();
  });
});

describe('previousText', () => {
  it('shows the round, place and best lap, or nothing without an earlier result', () => {
    expect(previousText(card(1, 1))).toBeNull();
    expect(previousText(card(1, 1, { previousLabel: 'Q1', previousPosition: 2, previousBestLapMs: 14203 })))
      .toBe('Q1: P2 · 14.203');
    expect(previousText(card(1, 1, { previousLabel: 'Practice', previousPosition: 5, previousBestLapMs: null })))
      .toBe('Practice: P5');
  });
});

describe('heatClashes', () => {
  it('flags two drivers of a heat who share a transponder number, either primary or secondary', () => {
    const cards = [
      card(1, 1, { racerName: 'Ann', transponders: ['5521'] }),
      card(2, 2, { racerName: 'Bob', transponders: ['9000', '5521'] }),
      card(3, 3, { transponders: ['7000', '7000'] }),
    ];
    const clashes = heatClashes(cards);
    expect(Object.keys(clashes)).toEqual(['1', '2']);
    expect(clashes[1]).toMatchObject({ number: '5521', names: ['Bob'] });
    expect(clashes[2]).toMatchObject({ number: '5521', names: ['Ann'] });
  });

  it('counts clashes across the layout; the same number in two heats is fine', () => {
    const layoutWith: HeatLayout = {
      1: [card(1, 1, { transponders: ['5521'] }), card(2, 2, { transponders: ['5521'] })],
      2: [card(3, 1, { transponders: ['5521'] })],
    };
    expect(clashCount(layoutWith)).toBe(2);
    expect(clashCount({ 1: [card(1, 1, { transponders: ['5521'] })], 2: [card(3, 1, { transponders: ['5521'] })] }))
      .toBe(0);
  });
});

describe('planBalance', () => {
  const lap = (entryId: number, place: number, ms: number | null, extra: Partial<RaceEntryDto> = {}) =>
    card(entryId, place, { previousBestLapMs: ms, previousLabel: ms ? 'Q1' : null, ...extra });

  it('evens up uneven heats by moving the last free driver, never a locked one', () => {
    const l: HeatLayout = {
      1: [lap(1, 1, 14000, { locked: true }), lap(2, 2, 14100), lap(3, 3, 14200), lap(4, 4, 14300)],
      2: [lap(5, 1, 14400)],
    };
    const plan = planBalance(newHeatDraft(l), [1, 2], new Set(), 'SIZES', true);

    expect(sizes(plan.layout, [1, 2])).toBe('3/2');
    expect(plan.steps).toHaveLength(1);
    expect(plan.steps[0]).toMatchObject({ kind: 'MOVE_HEAT', raceId: 1, targetRaceId: 2, allRounds: true });
    expect(plan.layout[1][0]).toMatchObject({ entryId: 1, locked: true });
    expect(plan.layout[2].map(c => c.entryId)).toContain(4);
  });

  it('does not move a driver out in front of a locked one, which would shift them', () => {
    const l: HeatLayout = {
      1: [lap(1, 1, 1), lap(2, 2, 2), lap(3, 3, 3, { locked: true })],
      2: [lap(4, 1, 4)],
    };
    expect(planBalance(newHeatDraft(l), [1, 2], new Set(), 'SIZES', false).steps).toHaveLength(0);
  });

  it('leaves a heat alone when it is passed as frozen, as a running heat is', () => {
    const l: HeatLayout = { 1: [lap(1, 1, 1), lap(2, 2, 2), lap(3, 3, 3)], 2: [lap(4, 1, 4)] };
    expect(planBalance(newHeatDraft(l), [1, 2], new Set([2]), 'SIZES', false).steps).toHaveLength(0);
  });

  it('leaves a locked heat and balanced heats alone', () => {
    const l: HeatLayout = { 1: [lap(1, 1, 1), lap(2, 2, 2), lap(3, 3, 3)], 2: [lap(4, 1, 4)] };
    expect(planBalance(newHeatDraft(l), [1, 2], new Set([1]), 'SIZES', false).steps).toHaveLength(0);
    const even: HeatLayout = { 1: [lap(1, 1, 1), lap(2, 2, 2)], 2: [lap(3, 1, 3), lap(4, 2, 4)] };
    expect(planBalance(newHeatDraft(even), [1, 2], new Set(), 'SIZES', false).steps).toHaveLength(0);
  });

  it('deals the unlocked drivers by earlier best lap in a snake, with no result last', () => {
    const l: HeatLayout = {
      1: [lap(1, 1, 15000), lap(2, 2, 14800), lap(3, 3, null), lap(4, 4, 14000)],
      2: [lap(5, 1, 14100), lap(6, 2, 14900), lap(7, 3, 14500), lap(8, 4, 14200)],
    };
    const plan = planBalance(newHeatDraft(l), [1, 2], new Set(), 'RESULTS', false);

    // Fastest to slowest: 4, 5, 8, 7, 2, 6, 1, 3 -> heat 1 gets ranks 1, 4, 5, 8; heat 2 gets 2, 3, 6, 7
    expect(plan.layout[1].map(c => c.entryId).sort()).toEqual([2, 3, 4, 7].sort());
    expect(plan.layout[2].map(c => c.entryId).sort()).toEqual([1, 5, 6, 8].sort());
    expect(sizes(plan.layout, [1, 2])).toBe('4/4');
    expect(plan.layout[1].map(c => c.gridPosition)).toEqual([1, 2, 3, 4]);
  });

  it('keeps a locked driver where they are when dealing by results', () => {
    const l: HeatLayout = {
      1: [lap(1, 1, 14000, { locked: true }), lap(2, 2, 15000)],
      2: [lap(3, 1, 14100), lap(4, 2, 14200)],
    };
    const plan = planBalance(newHeatDraft(l), [1, 2], new Set(), 'RESULTS', false);
    expect(plan.layout[1][0].entryId).toBe(1);
    expect(plan.layout[1][0].locked).toBe(true);
  });

  it('stages everything Balance did as one undo', () => {
    const l: HeatLayout = { 1: [lap(1, 1, 1), lap(2, 2, 2), lap(3, 3, 3)], 2: [lap(4, 1, 4)] };
    const base = newHeatDraft(l);
    const plan = planBalance(base, [1, 2], new Set(), 'SIZES', false);
    const staged = heatDraftReducer(base, { type: 'stage', ...plan });
    expect(staged.steps).toHaveLength(plan.steps.length);
    expect(heatDraftReducer(staged, { type: 'undo' }).steps).toHaveLength(0);
    expect(heatDraftReducer(base, { type: 'stage', layout: l, steps: [] })).toBe(base);
  });
});
