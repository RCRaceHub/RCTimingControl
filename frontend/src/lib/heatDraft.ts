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
  | { type: 'stage'; layout: HeatLayout; steps: HeatLayoutStep[] }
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
    case 'stage': {
      // Many steps made at once (Balance) are one entry in the history, so one Undo takes them all back
      if (action.steps.length === 0) return state;
      return {
        ...state,
        layout: action.layout,
        steps: [...state.steps, ...action.steps],
        past: [...state.past, { layout: state.layout, steps: state.steps }],
        future: [],
      };
    }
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

/** The drivers of a heat who share a transponder number with another driver of it, by entry id, with who and what. */
export type HeatClashes = Record<number, { entryId: number; names: string[]; number: string }>;

/**
 * Drivers in one heat who have the same transponder number as someone else in it (#1120). The same number in two
 * different heats is fine, and so is one driver's own primary and secondary being the same. A driver sharing with
 * several is listed once, with the first shared number.
 */
export function heatClashes(cards: RaceEntryDto[]): HeatClashes {
  const byNumber = new Map<string, RaceEntryDto[]>();
  for (const card of cards) {
    for (const number of new Set(card.transponders ?? [])) {
      byNumber.set(number, [...(byNumber.get(number) ?? []), card]);
    }
  }
  const clashes: HeatClashes = {};
  for (const [number, sharing] of byNumber) {
    if (sharing.length < 2) continue;
    for (const card of sharing) {
      clashes[card.entryId] ??= {
        entryId: card.entryId,
        number,
        names: sharing.filter(c => c !== card).map(c => c.racerName),
      };
    }
  }
  return clashes;
}

/** How many drivers of the layout have a clash, for the draft bar. */
export function clashCount(layout: HeatLayout): number {
  return Object.values(layout).reduce((n, cards) => n + Object.keys(heatClashes(cards)).length, 0);
}

export type BalanceMode = 'SIZES' | 'RESULTS';

/** A faster best lap ranks first; a driver with no earlier result goes last. */
function rank(card: RaceEntryDto): number {
  return card.previousBestLapMs && card.previousBestLapMs > 0 ? card.previousBestLapMs : Number.MAX_SAFE_INTEGER;
}

/**
 * Plans how to balance the heats of one round and class (#1117), as the steps and layout to stage, without touching
 * the draft: it runs the moves through {@link heatDraftReducer} so every step obeys the same lock rules the server
 * enforces. Locked drivers and locked heats never move. SIZES moves the last unlocked driver of the biggest heat to
 * the smallest until they differ by one or less. RESULTS first evens the sizes, then deals the unlocked drivers of
 * the open heats by earlier best lap in a snake (fastest into heat 1, 2, ... then back), keeping each heat's number
 * of unlocked drivers, and orders each heat by that rank where its locked drivers allow.
 */
export function planBalance(
  draft: HeatDraft,
  raceIds: number[],
  lockedHeats: ReadonlySet<number>,
  mode: BalanceMode,
  allRounds: boolean,
): { layout: HeatLayout; steps: HeatLayoutStep[] } {
  let state = newHeatDraft(draft.layout);
  // Spreading by results re-deals this round's drivers, so other rounds could not follow it consistently
  if (mode === 'RESULTS') allRounds = false;
  const open = raceIds.filter(id => !lockedHeats.has(id));
  const size = (id: number) => state.layout[id]?.length ?? 0;
  const moveHeat = (raceId: number, entryId: number, targetRaceId: number) => {
    if (refusal(state.layout, lockedHeats, raceId, entryId, targetRaceId)) return false;
    state = heatDraftReducer(state, { type: 'moveHeat', raceId, entryId, targetRaceId, allRounds });
    return true;
  };

  // Even up the sizes of the open heats, taking the last driver who is free to move
  for (let guard = 0; guard < 500 && open.length > 1; guard++) {
    const sorted = [...open].sort((a, b) => size(b) - size(a));
    const smallest = sorted[sorted.length - 1];
    // The biggest heat may have nobody free to move, so try each bigger heat in turn
    let moved = false;
    for (const donor of sorted) {
      if (size(donor) - size(smallest) <= 1) break;
      const mover = [...state.layout[donor]].reverse().find(c => !refusal(state.layout, lockedHeats, donor,
        c.entryId, smallest));
      if (mover && moveHeat(donor, mover.entryId, smallest)) {
        moved = true;
        break;
      }
    }
    if (!moved) break;
  }

  if (mode === 'RESULTS' && open.length > 1) {
    const free = (id: number) => state.layout[id].filter(c => !c.locked);
    const room = new Map(open.map(id => [id, free(id).length] as const));
    const ranked = open.flatMap(free).sort((a, b) => rank(a) - rank(b));
    const target = new Map<number, RaceEntryDto[]>(open.map(id => [id, []] as const));
    let slot = 0;
    for (const card of ranked) {
      let pass = Math.floor(slot / open.length);
      let at = pass % 2 === 0 ? slot % open.length : open.length - 1 - (slot % open.length);
      while (target.get(open[at])!.length >= room.get(open[at])!) {
        slot++;
        pass = Math.floor(slot / open.length);
        at = pass % 2 === 0 ? slot % open.length : open.length - 1 - (slot % open.length);
      }
      target.get(open[at])!.push(card);
      slot++;
    }
    // Send each driver who is in the wrong heat to the right one; a driver only leaves a heat that keeps another
    for (let pass = 0; pass < open.length * ranked.length + 1; pass++) {
      let moved = false;
      for (const id of open) {
        for (const card of free(id)) {
          const home = open.find(h => target.get(h)!.some(c => c.entryId === card.entryId));
          if (home !== undefined && home !== id && moveHeat(id, card.entryId, home)) moved = true;
        }
      }
      if (!moved) break;
    }
    // Order each heat by rank where the locked drivers allow it
    for (const id of open) {
      // A heat without grid places yet cannot be reordered
      if (state.layout[id].some(c => c.gridPosition == null)) continue;
      const ordered = state.layout[id].filter(c => !c.locked).sort((a, b) => rank(a) - rank(b));
      const want = state.layout[id].map(c => (c.locked ? c : ordered.shift()!));
      for (let place = 1; place <= want.length; place++) {
        const current = state.layout[id];
        const wanted = want[place - 1];
        if (current[place - 1]?.entryId === wanted.entryId || wanted.locked) continue;
        state = heatDraftReducer(state, { type: 'moveGrid', raceId: id, entryId: wanted.entryId,
          targetPosition: place, allRounds });
      }
    }
  }
  return { layout: state.layout, steps: state.steps };
}
