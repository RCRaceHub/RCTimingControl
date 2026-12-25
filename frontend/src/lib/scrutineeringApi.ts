import api from './api';

/** One line of a scrutineering checklist, as the admin edits it and the scrutineer sees it (#1156). */
export interface ScrutineeringItem {
  id?: number | null;
  name: string;
  limitText: string | null;
  applies: 'ALL' | 'RANDOM';
  randomPercent: number;
  carryOver: 'EVERY_HEAT' | 'ONCE';
  postRace: boolean;
}

export type ScrutineeringItemState = 'PASSED' | 'FAILED' | 'UNCHECKED';

/** Where one checklist item stands for a driver in a race. */
export interface ScrutineeringItemStatus {
  item: ScrutineeringItem & { id: number };
  state: ScrutineeringItemState;
  note: string | null;
  /** False for a random item the driver was not picked for. */
  required: boolean;
}

export interface ScrutineerDriver {
  entryId: number;
  name: string;
  carNumber: string | null;
  gridPosition: number | null;
  transponders: string[];
  cleared: boolean;
  failed: boolean;
  items: ScrutineeringItemStatus[];
}

export interface ScrutineerRace {
  raceId: number;
  roundId: number;
  label: string;
  status: string;
  held: boolean;
  drivers: ScrutineerDriver[];
}

export interface ScrutineeringEvent {
  id: number;
  name: string;
  holds: boolean;
}

export type ScrutineeringMode = 'OFF' | 'RECORD' | 'HOLD';

export interface RecordCheckInput {
  itemId: number;
  raceId: number;
  result: 'PASS' | 'FAIL';
  postRace?: boolean;
  note?: string;
}

export type ScrutineeringFlagKind = 'POST_RACE' | 'RECHECK';
export type ScrutineeringFlagStatus = 'OPEN' | 'PENALISED' | 'DISMISSED' | 'CLEARED';

/** A failed post-race check waiting for a decision, or a car flagged for a recheck (#1161). */
export interface ScrutineeringFlag {
  id: number;
  entryId: number;
  driver: string;
  raceId: number | null;
  race: string | null;
  kind: ScrutineeringFlagKind;
  status: ScrutineeringFlagStatus;
  reason: string | null;
  raisedAt: string;
  resolvedAt: string | null;
  resolutionNote: string | null;
}

/** A finished race with the drivers that have after-the-race items to check. */
export interface PostRaceRace {
  raceId: number;
  label: string;
  drivers: ScrutineerDriver[];
}

export interface ScrutineeringHold {
  held: boolean;
  uncheckedEntryIds: number[];
}

/** Calls for scrutineering: the scrutineer screen, the class checklists, the event's mode and a race's hold. */
export const scrutineeringApi = {
  events: async () => (await api.get<ScrutineeringEvent[]>('/api/v1/scrutineering/events')).data,
  openRaces: async (eventId: number) =>
    (await api.get<ScrutineerRace[]>(`/api/v1/scrutineering/events/${eventId}/open-races`)).data,
  postRace: async (eventId: number) =>
    (await api.get<PostRaceRace[]>(`/api/v1/scrutineering/events/${eventId}/post-race`)).data,
  flags: async (eventId: number) =>
    (await api.get<ScrutineeringFlag[]>(`/api/v1/scrutineering/events/${eventId}/flags`)).data,
  raiseRecheck: async (entryId: number, note?: string) =>
    (await api.post<ScrutineeringFlag>(`/api/v1/scrutineering/entries/${entryId}/recheck`, { note })).data,
  penaliseFlag: async (flagId: number, penaltyType: 'LAP' | 'TIME', value: number, note?: string) =>
    (await api.post<ScrutineeringFlag>(`/api/v1/scrutineering/flags/${flagId}/penalise`, { penaltyType, value, note }))
      .data,
  decideFlag: async (flagId: number, action: 'dismiss' | 'clear', note?: string) =>
    (await api.post<ScrutineeringFlag>(`/api/v1/scrutineering/flags/${flagId}/${action}`, { note })).data,
  record: async (entryId: number, input: RecordCheckInput) =>
    (await api.post<ScrutineeringItemStatus[]>(`/api/v1/scrutineering/entries/${entryId}/checks`, input)).data,
  template: async (racingClassId: number) =>
    (await api.get<ScrutineeringItem[]>(`/api/v1/admin/scrutineering/classes/${racingClassId}/items`)).data,
  saveTemplate: async (racingClassId: number, items: ScrutineeringItem[]) =>
    (await api.put<ScrutineeringItem[]>(`/api/v1/admin/scrutineering/classes/${racingClassId}/items`, items)).data,
  suggestions: async () => (await api.get<ScrutineeringItem[]>('/api/v1/admin/scrutineering/suggestions')).data,
  getMode: async (eventId: number) =>
    (await api.get<{ mode: ScrutineeringMode }>(`/api/v1/race-control/events/${eventId}/scrutineering-mode`)).data.mode,
  setMode: async (eventId: number, mode: ScrutineeringMode) =>
    (await api.put<{ mode: ScrutineeringMode }>(`/api/v1/race-control/events/${eventId}/scrutineering-mode`, { mode }))
      .data.mode,
  hold: async (raceId: number) =>
    (await api.get<ScrutineeringHold>(`/api/v1/race-control/races/${raceId}/scrutineering-hold`)).data,
  setHold: async (raceId: number) =>
    (await api.post<ScrutineeringHold>(`/api/v1/race-control/races/${raceId}/scrutineering-hold`)).data,
  releaseHold: async (raceId: number, reason: string) =>
    (await api.delete<ScrutineeringHold>(`/api/v1/race-control/races/${raceId}/scrutineering-hold`, { data: { reason } }))
      .data,
};
