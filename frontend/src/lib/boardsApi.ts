import api from './api';
import type { BattleGroup } from './battles';
import type { SectorBoard, SectorResults } from './sectors';
import type { LiveTimingRowDto, QualifyingRoundPlace, ResultRow } from './raceControlApi';

// Anonymous spectator board endpoints (L12). Every call here is public, so a board never
// trips the 401 → /login redirect in the shared axios client.

export type BoardRaceDto = {
  finalsRound?: number | null;
  raceId: number;
  label: string;
  roundType: string;
  roundNumber: number;
  className: string;
  heatNumber: number;
  finalLetter: string | null;
  status: 'PENDING' | 'GRID' | 'RUNNING' | 'STOPPED' | 'FINISHED';
  /** The colour the club picked for the class as #rrggbb, or null for none. */
  classColour?: string | null;
  /** Places at the front of this final that move up into the final above it; 0 or missing for none. */
  bumpUpPlaces?: number;
};

/** Auto run as a board shows it: a count to the next start, or why it is waiting. */
export type AutoRunBoardDto = {
  phase: 'WAITING' | 'RACING' | 'HELD';
  heldReason: 'FINALS' | 'SPAN_HANDOVER' | 'NO_DRIVERS' | 'REFUSED' | null;
  /** When the next race starts, while waiting. */
  startAt: string | null;
  /** The server's clock when this was built. */
  serverTime: string;
};

export type NowNextDto = {
  eventId: number | null;
  eventName: string | null;
  currentRace: BoardRaceDto | null;
  nextRace: BoardRaceDto | null;
  lastCompletedRace: BoardRaceDto | null;
  /** Null unless automatic race progression is on for the event. */
  autoRun?: AutoRunBoardDto | null;
};

/** One driver in the combined result of an A final run in legs: lowest points wins. */
export type FinalLegsRow = {
  position: number;
  entryId: number;
  competitorId: number | null;
  driverName: string;
  carNumber: string | null;
  points: number;
  laps: number;
  timeMs: number;
  legPoints: number[];
  counted: boolean[];
};

export type FinalLegs = {
  eventClassId: number;
  className: string;
  /** The final these legs belong to: A, or any final when the event runs every final in legs. */
  finalLetter: string;
  legs: number;
  legsFinished: number;
  legsCounted: number;
  complete: boolean;
  rows: FinalLegsRow[];
};

/**
 * The combined result of a class that runs its finals in rounds. Each row's legPoints and counted hold one value for
 * each of scoredRounds.
 */
export type FinalsRounds = {
  eventClassId: number;
  className: string;
  rounds: number;
  roundsCounted: number;
  /** The round numbers in the table: those finished with no final abandoned. */
  scoredRounds: number[];
  /** False until every final of every round has finished, so the order is provisional. */
  complete: boolean;
  rows: FinalLegsRow[];
};

export type ResultsBoardDto = {
  eventId: number | null;
  eventName: string | null;
  race: BoardRaceDto | null;
  results: ResultRow[];
  /** The A final's combined result when the race is one of its legs. */
  legs?: FinalLegs | null;
};

export type QualifyingBoardRow = {
  position: number;
  entryId: number;
  driverName: string;
  carNumber: string | null;
  lapsCompleted: number;
  bestLapMs: number | null;
  /** The low-points total when the class ranks qualifying round by round, else null. */
  points: number | null;
  /** The place in each finished round, in round order; empty unless the class ranks round by round. */
  rounds: QualifyingRoundPlace[];
  /** The heat, when the class's heats are separate overall races (positions count from 1 in each); else null. */
  heat?: number | null;
  /** What the place earns in the event's championship; set only for a class with no finals, once its heats are done. */
  championshipPoints?: number | null;
  /** The quickest run of the table's consecutive laps in a row, for a CONSECUTIVE_LAPS table; null with no full run. */
  bestRunMs?: number | null;
};

export type QualifyingBoardTable = {
  eventClassId: number;
  className: string;
  heatsFinished: number;
  heatsTotal: number;
  finalsStarted: boolean;
  rows: QualifyingBoardRow[];
  /** How the rows are ordered; absent (an older server) reads as TOTAL_LAPS. */
  rankedBy?: 'POINTS' | 'TOTAL_LAPS' | 'FASTEST_LAP' | 'CONSECUTIVE_LAPS';
  /** The laps in a row a CONSECUTIVE_LAPS table adds up; null otherwise. */
  consecutiveLaps?: number | null;
};

export type QualifyingBoardDto = {
  eventId: number | null;
  eventName: string | null;
  tables: QualifyingBoardTable[];
};

export type FinalsBoardFinal = {
  /** Which round of finals it is; null or absent when the class has one. */
  finalsRound?: number | null;
  letter: string;
  status: BoardRaceDto['status'];
  /** The final was abandoned: no result is coming. */
  abandoned: boolean;
  /** The finished final's result, best first; the first leg's when the A final is run in legs. */
  results: ResultRow[];
  /** The A final's combined result when it is run in legs; it is the final's order. */
  legs: FinalLegs | null;
};

export type FinalsBoardClass = {
  /** The combined result of a class run in rounds of finals; null or absent otherwise. */
  rounds?: FinalsRounds | null;
  eventClassId: number;
  className: string;
  finalsFinished: number;
  finalsTotal: number;
  finals: FinalsBoardFinal[];
};

export type FinalsBoardDto = {
  eventId: number | null;
  eventName: string | null;
  classes: FinalsBoardClass[];
};

export type PodiumPlace = { position: number; driverName: string; carNumber: string | null };

export type PodiumCategoryLeader = {
  category: string;
  driverName: string;
  carNumber: string | null;
  /** The driver's place in the class's finals taken together; 1 for the class winner. */
  overallPosition: number;
};

export type PodiumBoardClass = {
  eventClassId: number;
  className: string;
  /** Every final of the class has finished; until then the category leaders are the best so far. */
  complete: boolean;
  /** The A final was abandoned: there is no podium and none is coming. */
  aFinalAbandoned: boolean;
  /** The first three finishers of the A final; empty until it has finished. */
  podium: PodiumPlace[];
  categoryLeaders: PodiumCategoryLeader[];
};

export type PodiumBoardDto = {
  eventId: number | null;
  eventName: string | null;
  classes: PodiumBoardClass[];
};

function eventParams(eventId: number | null | undefined) {
  return eventId ? { params: { eventId } } : undefined;
}

export async function getNowNext(eventId?: number | null): Promise<NowNextDto> {
  const { data } = await api.get<NowNextDto>('/api/v1/boards/now-next', eventParams(eventId));
  return data;
}

export async function getResultsBoard(eventId?: number | null): Promise<ResultsBoardDto> {
  const { data } = await api.get<ResultsBoardDto>('/api/v1/boards/results', eventParams(eventId));
  return data;
}

export async function getQualifyingBoard(eventId?: number | null): Promise<QualifyingBoardDto> {
  const { data } = await api.get<QualifyingBoardDto>('/api/v1/boards/qualifying', eventParams(eventId));
  return data;
}

/** One driver in the live qualifying table (#480). */
export type LiveQualifyingRow = {
  position: number;
  /** The place before the heat counted; null for a driver with no earlier result. */
  previousPosition: number | null;
  entryId: number;
  driverName: string;
  carNumber: string | null;
  points: number | null;
  lapsCompleted: number;
  bestLapMs: number | null;
  /** The driver is in the heat on track (or the one that just ended). */
  live: boolean;
  /** The driver's heat in this round has not run yet. */
  waiting: boolean;
};

/** One driver in the order inside the heat's round: laps, then total time. */
export type LiveRoundRow = {
  position: number;
  /** The place before the heat counted; null for a driver not yet in the round. */
  previousPosition: number | null;
  entryId: number;
  driverName: string;
  carNumber: string | null;
  lapsCompleted: number;
  totalTimeMs: number | null;
  bestLapMs: number | null;
  /** The driver is in the heat on track (or the one that just ended). */
  live: boolean;
};

export type LiveQualifyingDto = {
  eventId: number | null;
  eventName: string | null;
  /** LIVE while the heat runs (a projection), FINISHED once it has ended, NONE with nothing to show. */
  phase: 'LIVE' | 'FINISHED' | 'NONE';
  raceId: number | null;
  raceLabel: string | null;
  className: string | null;
  roundNumber?: number | null;
  /** QUALIFIER or PRACTICE; absent or null with nothing to show. */
  roundType?: 'QUALIFIER' | 'PRACTICE' | 'FINAL' | null;
  /** For a final: the board's title ("Buggy A final") and the headings over the leg and the combined order. */
  heading?: string | null;
  roundTitle?: string | null;
  overallTitle?: string | null;
  /** For practice, what the time columns hold, such as "Best 3 laps in a row"; null for qualifying. */
  rankingLabel?: string | null;
  /** The overall order, as it would stand if the heat ended now. */
  rows: LiveQualifyingRow[];
  /** The order inside the heat's round; empty when the class has no rounds to show. */
  roundRows?: LiveRoundRow[];
};

export async function getLiveQualifying(eventId?: number | null): Promise<LiveQualifyingDto> {
  const { data } = await api.get<LiveQualifyingDto>('/api/v1/boards/live-qualifying', eventParams(eventId));
  return data;
}

export async function getFinalsBoard(eventId?: number | null): Promise<FinalsBoardDto> {
  const { data } = await api.get<FinalsBoardDto>('/api/v1/boards/finals', eventParams(eventId));
  return data;
}

export async function getPodiumBoard(eventId?: number | null): Promise<PodiumBoardDto> {
  const { data } = await api.get<PodiumBoardDto>('/api/v1/boards/podium', eventParams(eventId));
  return data;
}

export async function getBoardLiveTiming(raceId: number): Promise<LiveTimingRowDto[]> {
  const { data } = await api.get<LiveTimingRowDto[]>(`/api/v1/boards/races/${raceId}/live-timing`);
  return data;
}

/** The club's thresholds a board draws with, in milliseconds (#505). */
export type BoardSettingsDto = {
  closeGapMs: number;
  lateMarginMs: number;
  /** Times are cut to hundredths of a second, not shown to thousandths. */
  truncateToHundredths: boolean;
  hiddenRowIcons: string[];
  /** The experiment liveCarImages is on: the live race board shows large car photos sized to the heat. */
  scaleCarImages: boolean;
};

export async function getBoardSettings(): Promise<BoardSettingsDto> {
  const { data } = await api.get<BoardSettingsDto>('/api/v1/boards/settings');
  return data;
}

/** The cars running close together in a race on track (#505); empty when none are close. */
export async function getBoardBattles(raceId: number): Promise<BattleGroup[]> {
  const { data } = await api.get<BattleGroup[]>(`/api/v1/boards/races/${raceId}/battles`);
  return data;
}

/** A race's sector times (#676): sectorCount is 0 when the club has no split decoders. */
export async function getBoardSectors(raceId: number): Promise<SectorBoard> {
  const { data } = await api.get<SectorBoard>(`/api/v1/boards/races/${raceId}/sectors`);
  return data;
}

/** The saved sector times of a finished race (#676): sectorCount is 0 when it has none. */
export async function getBoardSectorResults(raceId: number): Promise<SectorResults> {
  const { data } = await api.get<SectorResults>(`/api/v1/boards/races/${raceId}/sector-results`);
  return data;
}

/** A race's clock: race time so far without stoppages, its length from the format, and whether it is counting. */
export type RaceClockDto = {
  raceId: number;
  status: BoardRaceDto['status'];
  elapsedMs: number;
  durationMs: number | null;
  remainingMs: number | null;
  running: boolean;
};

export async function getRaceClock(raceId: number): Promise<RaceClockDto> {
  const { data } = await api.get<RaceClockDto>(`/api/v1/boards/races/${raceId}/clock`);
  return data;
}

/** Time left before the race is closed by force; null while no limit is counting down. */
export type ForcedCloseDto = {
  closesInMs: number | null;
};

export async function getForcedClose(raceId: number): Promise<ForcedCloseDto> {
  const { data } = await api.get<ForcedCloseDto>(`/api/v1/boards/races/${raceId}/closes-in`);
  return data;
}

/** The fastest lap so far in the other finished heats of a race's round and class; both null when there is none. */
export type RoundFastestLapDto = {
  lapMs: number | null;
  driverName: string | null;
};

export async function getRoundFastestLap(raceId: number): Promise<RoundFastestLapDto> {
  const { data } = await api.get<RoundFastestLapDto>(`/api/v1/boards/races/${raceId}/round-fastest-lap`);
  return data;
}

/** One car's place at the end of one lap of a race on track, for the live position chart. */
export type LapPlace = {
  lap: number;
  entryId: number;
  position: number;
};

export async function getPositionHistory(raceId: number): Promise<LapPlace[]> {
  const { data } = await api.get<LapPlace[]>(`/api/v1/boards/races/${raceId}/position-history`);
  return data;
}

/** What the overlay's ticker scrolls besides the live stats; names are as the public may see them. */
export type TickerDto = {
  nextRace: string | null;
  nextDrivers: string[];
  marshals: string[];
  /** The drivers marshalling the race on track. */
  currentMarshals: string[];
  /** True while a bump-up final waits on the final below, so who marshals it isn't known yet. */
  marshalsPending: boolean;
  topQualifiers: { className: string; driverName: string; bestLapMs: number | null }[];
};

/** One driver on the public scrutineering board. Only whether they are checked is ever shown. */
export interface ScrutineeringBoardDriver { name: string; carNumber: string | null; checked: boolean }
export interface ScrutineeringBoardRace { label: string; status: string; drivers: ScrutineeringBoardDriver[] }
export interface ScrutineeringBoardDto {
  eventId: number | null;
  eventName: string | null;
  /** False when the event does not use scrutineering. */
  collecting: boolean;
  races: ScrutineeringBoardRace[];
}

export async function getScrutineeringBoard(eventId?: number | null): Promise<ScrutineeringBoardDto> {
  const { data } = await api.get<ScrutineeringBoardDto>('/api/v1/boards/scrutineering', eventParams(eventId));
  return data;
}

export async function getTicker(eventId?: number | null): Promise<TickerDto> {
  const { data } = await api.get<TickerDto>('/api/v1/boards/ticker', eventParams(eventId));
  return data;
}

/** A driver and the number that earned a standout: places or laps, or a time in milliseconds. */
export type HighlightMark = { driverName: string; value: number };

/**
 * The standouts of a set of runs: places gained (the biggest climber) and lost against the grid, the best 3 and 5 lap
 * average, the flying lap (ms under the driver's own average so far), the most consistent driver (lap time spread in
 * ms) and the most laps beyond the driver's previous heat of the same round type.
 */
export type HighlightScope = {
  gained: HighlightMark | null;
  lost: HighlightMark | null;
  avg3: HighlightMark | null;
  avg5: HighlightMark | null;
  flying: HighlightMark | null;
  consistent: HighlightMark | null;
  improved: HighlightMark | null;
};

/** The standouts of a heat (live while it runs) and of its round, for the overlay's ticker. */
export type RaceHighlightsDto = { heat: HighlightScope; round: HighlightScope };

export async function getRaceHighlights(raceId: number): Promise<RaceHighlightsDto> {
  const { data } = await api.get<RaceHighlightsDto>(`/api/v1/boards/races/${raceId}/highlights`);
  return data;
}

/** A sponsor of an event: its name and the address of its logo, if it has one. */
export type SponsorDto = { id: number; name: string; logoUrl: string | null };

/**
 * The sponsors for the overlay's sponsor bar in display order (#518): the overlay theme's own when `themeId` is
 * given and that theme has any, otherwise the event's.
 */
export async function getSponsors(eventId?: number | null, themeId?: number | null): Promise<SponsorDto[]> {
  const { data } = await api.get<SponsorDto[]>('/api/v1/boards/sponsors', {
    params: { ...eventParams(eventId)?.params, ...(themeId != null ? { themeId } : {}) },
  });
  return data;
}

/**
 * The sponsors for the Sponsors page the screens show when racing is quiet: the event's, or when it has none the club's
 * default overlay theme's.
 */
export async function getSponsorsPage(eventId?: number | null): Promise<SponsorDto[]> {
  const { data } = await api.get<SponsorDto[]>('/api/v1/boards/sponsors-page', eventParams(eventId));
  return data;
}

/** What the public may see of one car in a race: headshot, car photo and the driver's own sponsors (#520). */
export type RaceMediaDto = {
  entryId: number;
  headshotUrl: string | null;
  carPhotoUrl: string | null;
  sponsors: string[];
  /** The colours an official set on the car as #rrggbb, in order; empty when none (#685). */
  carColours: string[];
};

/** The pictures and driver sponsors for the cars of a race; cars with nothing to show are left out, and a hidden name leaves only the car colours. */
export async function getRaceMedia(raceId: number): Promise<RaceMediaDto[]> {
  const { data } = await api.get<RaceMediaDto[]>(`/api/v1/boards/races/${raceId}/media`);
  return data;
}

/** A saved overlay theme: a name and the designer's choices as a JSON object (see `overlayDesignFromTheme`). */
export type OverlayThemeDto = { id: number; name: string; design: Record<string, unknown>; isDefault: boolean };

/** The club's default overlay theme, which the plain overlay address opens; null when none is set (204). */
export async function getDefaultOverlayTheme(): Promise<OverlayThemeDto | null> {
  const { data } = await api.get<OverlayThemeDto | ''>('/api/v1/boards/overlay-themes/default');
  return data === '' ? null : data;
}

/** One saved overlay theme, for the overlay opened with `?look=ID`; a 404 means there is no such theme. */
export async function getOverlayTheme(id: number): Promise<OverlayThemeDto> {
  const { data } = await api.get<OverlayThemeDto>(`/api/v1/boards/overlay-themes/${id}`);
  return data;
}

/** A driver the Listen page can follow at a meeting: a competitor with each of their entries there (#1007). */
export type DriverVoiceDriver = { competitorId: number; name: string; entryIds: number[] };

/** The drivers to pick from at a meeting, by name. */
export async function getDriverVoiceDrivers(eventId: number): Promise<DriverVoiceDriver[]> {
  const { data } = await api.get<DriverVoiceDriver[]>(`/api/v1/boards/events/${eventId}/driver-voice/drivers`);
  return data;
}

/** Whether spoken driver cues are being sent for a race (#1007). */
export async function getDriverVoiceStatus(raceId: number): Promise<{ enabled: boolean }> {
  const { data } = await api.get<{ enabled: boolean }>(`/api/v1/boards/races/${raceId}/driver-voice`);
  return data;
}

/** One named driver in the public practice table; no transponder number, and times in milliseconds. */
export interface PublicPracticeRowDto {
  position: number;
  name: string;
  laps: number;
  bestLapMs: number | null;
  bestConsecutiveNMs: number | null;
  lastLapMs: number | null;
  runs: number;
}

/** The open practice table for drivers' phones. */
export interface PublicPracticeDto {
  /** RUNNING, STOPPED (the latest session, ended) or NONE when no session has run. */
  status: 'RUNNING' | 'STOPPED' | 'NONE';
  sessionName: string | null;
  bestLapN: number | null;
  rows: PublicPracticeRowDto[];
}

export async function getPublicPractice(): Promise<PublicPracticeDto> {
  const { data } = await api.get<PublicPracticeDto>('/api/v1/boards/practice');
  return data;
}
