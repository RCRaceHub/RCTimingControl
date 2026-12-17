import { describe, it, expect } from 'vitest';
import type { RaceEntryDto } from '@/lib/raceControlApi';
import { heatDraftReducer, newHeatDraft, previousText, refusal, sizes, type HeatLayout } from './heatDraft';

const card = (entryId: number, place: number, extra: Partial<RaceEntryDto> = {}): RaceEntryDto => ({
  entryId, racerName: `Driver ${entryId}`, carNumber: String(place), gridPosition: place, locked: false,
  previousLabel: null, previousPosition: null, previousBestLapMs: null, ...extra,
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
