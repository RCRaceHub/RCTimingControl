import { fmtMs } from '@/lib/format';
import type { HeatLayoutStep, RaceEntryDto } from '@/lib/raceControlApi';

/** The drivers of each heat in grid order, by race id: the heat organiser's working copy of the line-ups. */
export type HeatLayout = Record<number, RaceEntryDto[]>;

/** The heat organiser's staged changes (#1115): a working copy, the steps that made it, and undo/redo history. */
export interface HeatDraft {
  base: HeatLayout;
  layout: HeatLayout;
  steps: HeatLayoutStep[];
  past: Snapshot[];
  future: Snapshot[];
}

interface Snapshot {
  layout: HeatLayout;
  steps: HeatLayoutStep[];
}

export type HeatDraftAction =
  | { type: 'load'; layout: HeatLayout }
  | { type: 'moveHeat'; raceId: number; entryId: number; targetRaceId: number; allRounds: boolean }
  | { type: 'moveGrid'; raceId: number; entryId: number; targetPosition: number; allRounds: boolean }
  | { type: 'undo' }
  | { type: 'redo' }
  | { type: 'discard' };

export function newHeatDraft(layout: HeatLayout): HeatDraft {
  return { base: layout, layout, steps: [], past: [], future: [] };
}

/** Grid places and car numbers run 1 to N again, as the server renumbers a heat after any change. */
function renumber(cards: RaceEntryDto[]): RaceEntryDto[] {
  if (cards.some(c => c.gridPosition == null)) return cards;
  return cards.map((c, i) => ({ ...c, gridPosition: i + 1, carNumber: String(i + 1) }));
}

/** Whether a staged change is allowed: locked drivers and heats stay as they are, and a heat is never emptied. */
export function refusal(
  layout: HeatLayout,
  lockedHeats: ReadonlySet<number>,
  raceId: number,
  entryId: number,
  targetRaceId: number | null,
): string | null {
  const from = layout[raceId] ?? [];
  const card = from.find(c => c.entryId === entryId);
  if (!card) return 'That driver is not in the heat any more';
  if (card.locked) return 'That driver is locked in place';
  if (lockedHeats.has(raceId) || (targetRaceId != null && lockedHeats.has(targetRaceId))) return 'That heat is locked';
  if (targetRaceId != null) {
    if (from.length === 1) return 'That is the only driver in the heat';
    const index = from.indexOf(card);
    if (from.some((c, i) => i > index && c.locked)) return 'Taking that driver out would shift a locked driver';
  }
  return null;
}

/** A locked driver must keep their place: refuses an order that moves one. */
function keepsLocked(before: RaceEntryDto[], after: RaceEntryDto[]): boolean {
  return before.every((c, i) => !c.locked || after[i]?.entryId === c.entryId);
}

function apply(state: HeatDraft, layout: HeatLayout, step: HeatLayoutStep): HeatDraft {
  return {
    ...state,
    layout,
    steps: [...state.steps, step],
    past: [...state.past, { layout: state.layout, steps: state.steps }],
    future: [],
  };
}

/** Pure reducer for {@link HeatDraft}; an action that cannot apply leaves the draft as it was. */
export function heatDraftReducer(state: HeatDraft, action: HeatDraftAction): HeatDraft {
  switch (action.type) {
    case 'load':
      // Staged changes stay as they are; the base moves on so Discard and a finished Apply show the server's layout
      return state.steps.length > 0 ? { ...state, base: action.layout } : newHeatDraft(action.layout);
    case 'discard':
      return newHeatDraft(state.base);
    case 'undo': {
      const last = state.past[state.past.length - 1];
      if (!last) return state;
      return {
        ...state,
        layout: last.layout,
        steps: last.steps,
        past: state.past.slice(0, -1),
        future: [...state.future, { layout: state.layout, steps: state.steps }],
      };
    }
    case 'redo': {
      const next = state.future[state.future.length - 1];
      if (!next) return state;
      return {
        ...state,
        layout: next.layout,
        steps: next.steps,
        past: [...state.past, { layout: state.layout, steps: state.steps }],
        future: state.future.slice(0, -1),
      };
    }
    case 'moveHeat': {
      const from = state.layout[action.raceId];
      const to = state.layout[action.targetRaceId];
      const card = from?.find(c => c.entryId === action.entryId);
      if (!from || !to || !card || action.raceId === action.targetRaceId) return state;
      return apply(state, {
        ...state.layout,
        [action.raceId]: renumber(from.filter(c => c !== card)),
        [action.targetRaceId]: renumber([...to, card]),
      }, { kind: 'MOVE_HEAT', raceId: action.raceId, entryId: action.entryId,
        targetRaceId: action.targetRaceId, allRounds: action.allRounds });
    }
    case 'moveGrid': {
      const heat = state.layout[action.raceId];
      const card = heat?.find(c => c.entryId === action.entryId);
      if (!heat || !card) return state;
      const rest = heat.filter(c => c !== card);
      const index = Math.max(0, Math.min(action.targetPosition - 1, rest.length));
      const order = [...rest.slice(0, index), card, ...rest.slice(index)];
      if (order.every((c, i) => c === heat[i]) || !keepsLocked(heat, order)) return state;
      return apply(state, { ...state.layout, [action.raceId]: renumber(order) },
        { kind: 'MOVE_GRID', raceId: action.raceId, entryId: action.entryId,
          targetPosition: action.targetPosition, allRounds: action.allRounds });
    }
  }
}

/** Heat sizes before and after the draft, for the draft bar. */
export function sizes(layout: HeatLayout, raceIds: number[]): string {
  return raceIds.map(id => layout[id]?.length ?? 0).join('/');
}

/** "Q1: P2 · 14.203" for a driver's latest earlier result, or null when there is none. */
export function previousText(d: RaceEntryDto): string | null {
  if (!d.previousLabel || d.previousPosition == null) return null;
  const best = d.previousBestLapMs ? ` · ${fmtMs(d.previousBestLapMs)}` : '';
  return `${d.previousLabel}: P${d.previousPosition}${best}`;
}
