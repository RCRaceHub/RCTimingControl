import api from './api';

// ── Types ──────────────────────────────────────────────────────────────────

export type PracticeStatus = 'IDLE' | 'RUNNING' | 'STOPPED';

export interface PracticeSessionDto {
  id: number;
  name: string;
  eventId: number | null;
  eventName: string | null;
  status: PracticeStatus;
  bestLapN: number;
  /** How long a transponder may be quiet before its next lap starts a new run */
  pauseSeconds: number;
  startedAt: string | null;
  stoppedAt: string | null;
  /** A race is running, so the session can't be started: practice and a race share the decoder */
  raceRunning: boolean;
  /** The free practice span of the day plan this session runs, or null */
  daySpanId: number | null;
}

export interface PracticeTimingRowDto {
  position: number;
  transponderNumber: string;
  userId: number | null;
  racerName: string;
  laps: number;
  bestLapMs: number | null;
  bestConsecutiveNMs: number | null;
  lastLapMs: number | null;
  /** How many runs the driver has had; a long pause between laps starts a new one */
  runs: number;
  isUnknown: boolean;
  /** Where a name chosen from history came from; only while the "Match practice drivers" experiment is on (#1177) */
  matchNote?: string | null;
  /** How many drivers' transponder lists hold this unknown car's number, when more than one does */
  suggestionCount?: number;
  /** Not on the entry list of the session's event; the car is still timed */
  notEntered?: boolean;
}

/** A driver whose transponder list holds a number, newest use first (#1177). */
export interface TransponderOwnerDto {
  competitorId: number;
  displayName: string;
  lastSeenAt: string;
  source: 'ENTRY' | 'IMPORT' | 'LINK' | 'PRACTICE' | 'MANUAL';
}

/** The drivers who have had this number, to suggest when naming a car; empty while the experiment is off. */
export const getTransponderOwners = (number: string) =>
  api.get<TransponderOwnerDto[]>(`/api/v1/practice-sessions/transponders/${encodeURIComponent(number)}/owners`)
    .then(r => r.data);

export interface CreateSessionRequest {
  name: string;
  eventId?: number;
  bestLapN?: number;
  pauseSeconds?: number;
  /** The free practice span of the event's day plan this session runs */
  daySpanId?: number;
}

/** Name a transponder in a session: an existing competitor, or a new walk-in made from a name. */
export interface LinkTransponderRequest {
  transponderNumber: string;
  competitorId?: number;
  newName?: string;
  /** Say a new name is a different person from the existing competitors it matches. */
  confirmNewCompetitor?: boolean;
}

export interface PracticeDriverDto {
  transponderNumber: string;
  competitorId: number;
  displayName: string | null;
}

// ── API client ─────────────────────────────────────────────────────────────

/** Create a new practice session. */
export const createSession = (req: CreateSessionRequest) =>
  api.post<PracticeSessionDto>('/api/v1/practice-sessions', req).then(r => r.data);

/** Fetch a single practice session by ID. */
export const getSession = (id: number) =>
  api.get<PracticeSessionDto>(`/api/v1/practice-sessions/${id}`).then(r => r.data);

/** List recent practice sessions. */
export const listSessions = (limit = 10) =>
  api.get<PracticeSessionDto[]>(`/api/v1/practice-sessions?limit=${limit}`).then(r => r.data);

/** Transition a session from IDLE → RUNNING. */
export const startSession = (id: number) =>
  api.post<PracticeSessionDto>(`/api/v1/practice-sessions/${id}/start`).then(r => r.data);

/** Transition a session from RUNNING → STOPPED. */
export const stopSession = (id: number) =>
  api.post<PracticeSessionDto>(`/api/v1/practice-sessions/${id}/stop`).then(r => r.data);

/** Get the live snapshot (in-memory) for a running session. */
export const getSnapshot = (id: number) =>
  api.get<PracticeTimingRowDto[]>(`/api/v1/practice-sessions/${id}/snapshot`).then(r => r.data);

/** Get the final results for a stopped session. */
export const getResults = (id: number) =>
  api.get<PracticeTimingRowDto[]>(`/api/v1/practice-sessions/${id}/results`).then(r => r.data);

/** Name a transponder in a session. A name matching someone already there answers 409 with the matches. */
export const linkTransponder = (id: number, req: LinkTransponderRequest) =>
  api.post<PracticeDriverDto>(`/api/v1/practice-sessions/${id}/link-transponder`, req).then(r => r.data);

/** One driver's practice across a day, added up over every session they were timed in. */
export interface PracticeDayRowDto {
  competitorId: number | null;
  name: string | null;
  transponderNumbers: string;
  sessions: number;
  runs: number;
  laps: number;
  bestLapMs: number | null;
  bestConsecutiveNMs: number | null;
}

export interface PracticeDayDto {
  date: string;
  bestLapN: number;
  sessions: PracticeSessionDto[];
  rows: PracticeDayRowDto[];
}

/** The day's practice; `date` is YYYY-MM-DD, today when left out. */
export const getPracticeDay = (date?: string, bestLapN?: number) =>
  api
    .get<PracticeDayDto>('/api/v1/practice-sessions/day', { params: { date, bestLapN } })
    .then(r => r.data);

/** Set or clear (null) the event whose entries name a session's cars. */
export const setSessionEvent = (id: number, eventId: number | null) =>
  api.put<PracticeSessionDto>(`/api/v1/practice-sessions/${id}/event`, { eventId }).then(r => r.data);
