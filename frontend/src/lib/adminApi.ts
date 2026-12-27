import api from './api';
import type { SponsorDto } from './boardsApi';

/** A competitor's optional headshot address and their own sponsors (#520). */
export type CompetitorMediaDto = { headshotUrl: string | null; sponsors: string[] };

// ── Types ──────────────────────────────────────────────────────────────────

export type EventStatus =
  | 'DRAFT'
  | 'PUBLISHED'
  | 'OPEN'
  | 'ENTRIES_CLOSED'
  | 'IN_PROGRESS'
  | 'COMPLETED';

export interface AdminEventListDto {
  id: number;
  name: string;
  eventDate: string; // ISO date e.g. "2026-06-15"
  status: EventStatus;
  trackName: string | null;
  /** Came from RaceHub, so its results can be sent back there */
  fromRaceHub: boolean;
}

export type StartType = 'STAGGER' | 'GRID' | 'ROLLING';
/** What a stagger start does with a car that crosses before its turn (#1038); absent reads as LOSE_EARLY_LAP. */
export type JumpStartRule = 'LOSE_EARLY_LAP' | 'KEEP_SLOT_WINDOW' | 'COUNT_AND_PENALISE';
export type QualifyingType = 'FTQ' | 'ROUND_BY_ROUND' | 'FASTEST_LAP' | 'CONSECUTIVE_LAPS';

export interface TimedRaceConfig {
  type: 'TIMED';
  durationMinutes: number;
  startType: StartType;
  /** Start of a final round; absent in older saved formats, which then use startType. */
  finalsStartType?: StartType;
  qualifyingType: QualifyingType;
  racePaddingMinutes: number;
  staggerIntervalSeconds: number;
  jumpStartRule?: JumpStartRule;
  /** Laps in a row the Consecutive Laps qualifying type adds up (1 to 20); absent (older saved formats) reads as 3. */
  consecutiveLaps?: number;
}

/** The heat size and gaps between races that every heat-and-finals format shares (backend `Pacing`, flat in the JSON). */
export interface Pacing {
  /** The most cars in a qualifying or practice heat; absent (older saved formats) reads as DEFAULT_MAX_CARS_PER_HEAT. */
  maxCarsPerHeat?: number;
  /** The pause between races in qualifying (and practice), in seconds; absent reads as DEFAULT_GAP_SECONDS. */
  qualifyingGapSeconds?: number;
  /** The pause between races in the finals, in seconds; absent reads as DEFAULT_GAP_SECONDS. */
  finalsGapSeconds?: number;
  /** Qualifying rounds reshuffle the heats so everyone meets as many rivals as possible (Reedy); absent is off. */
  rotateHeats?: boolean;
  /** What a stagger start does with a car that crosses early; absent is LOSE_EARLY_LAP. */
  jumpStartRule?: JumpStartRule;
  /** Laps in a row the Consecutive Laps qualifying type adds up (1 to 20); absent reads as 3. */
  consecutiveLaps?: number;
  /** Tie on qualifying points goes to the most 1sts, then 2nds, then the fastest counting round (Reedy); absent is off. */
  firstsTieBreak?: boolean;
  /** The class is decided by its heats alone: no finals are made and no finals span is needed (Reedy Invitational). */
  heatsOnly?: boolean;
}

/** What a format without a saved heat size or gap uses; the same numbers as the backend's RaceFormatConfig. */
export const DEFAULT_MAX_CARS_PER_HEAT = 6;
export const DEFAULT_GAP_SECONDS = 120;

export interface BumpUpConfig extends Pacing {
  type: 'BUMP_UP';
  qualifyingHeats: number;
  heatDurationMinutes: number;
  bestHeatsCount: number;
  gridSize: number;
  bumpSpots: number;
  qualifyingStartType: StartType;
  finalsStartType: StartType;
  qualifyingType: QualifyingType;
  racePaddingMinutes: number;
  staggerIntervalSeconds: number;
  /** How many times the finals are run; 0, 1 or absent (older saved formats) means once. */
  finalsRounds?: number;
  /** How many rounds of finals count towards the class result; 0 or absent means all. */
  finalsRoundsCounted?: number;
  /** Races the A final is run in (3 for ROAR, 2 for Reedy open); 0 or 1 for a single race. The lower finals run once. */
  finalLegs?: number;
  /** How many of a driver's A final legs count; 0 or missing for all of them. */
  legsCounted?: number;
  /** Each car gets its own place in a qualifying round, even on identical laps and time. */
  splitTiedPlaces?: boolean;
  /** Round by round rules of BRCA and ROAR: flat points for a driver with no laps, and the countback tie-break. */
  brcaQualifying?: boolean;
  /** The winner of a qualifying round scores 0 and second place 2. */
  winnerScoresZeroInQualifying?: boolean;
  /** The winner of an A final leg scores 0 and second place 2 (ROAR triple A main). */
  winnerScoresZeroInLegs?: boolean;
  /** A driver who wins the first two A final legs sits out the third (ROAR). */
  doubleWinnerSitsOut?: boolean;
  /** A tie on A final leg points goes to the better place in the last leg (Reedy open). */
  lastLegBreaksTies?: boolean;
  /** The race scoring system the options above were set from; the server copies its values over them on save. */
  scoringSystemId?: number | null;
}

export interface PointsFinalsConfig extends Pacing {
  type: 'POINTS_FINALS';
  qualifyingHeats: number;
  finalsCount: number;
  finalDurationMinutes: number;
  heatDurationMinutes: number;
  qualifyingStartType: StartType;
  finalsStartType: StartType;
  qualifyingType: QualifyingType;
  racePaddingMinutes: number;
  staggerIntervalSeconds: number;
  /** Rounds that count when qualifying is round by round; 0 or missing counts them all. */
  bestHeatsCount?: number;
  /** Each car gets its own place in a round, even on identical laps and time. */
  splitTiedPlaces?: boolean;
  /** BRCA round by round rules: flat points for a driver with no laps, and the BRCA tie-break. */
  brcaQualifying?: boolean;
  /** Longest a race may run in seconds, from its start; 0 or missing for no limit. BRCA uses 390. */
  maxRaceWindowSeconds?: number;
  /** Cars on each final's grid; 0 or missing splits the field evenly. BRCA uses 10. */
  carsPerFinal?: number;
  /** Fill the finals from the top (A with ranks 1 to carsPerFinal, the lowest final with the rest). */
  fillTopFirst?: boolean;
  /** Races the A final is run in; 0 or 1 for a single race. BRCA uses 3. */
  finalLegs?: number;
  /** How many of a driver's A final legs count; 0 or missing for all of them. BRCA uses 2. */
  legsCounted?: number;
  /** The winner of a qualifying round scores 0 and second place 2 (ROAR, EFRA, BRCA Qual-Points). */
  winnerScoresZeroInQualifying?: boolean;
  /** The winner of an A final leg scores 0 and second place 2 (ROAR triple A main). */
  winnerScoresZeroInLegs?: boolean;
  /** A driver who wins the first two A final legs sits out the third (ROAR). */
  doubleWinnerSitsOut?: boolean;
  /** A tie on A final leg points goes to the better place in the last leg (Reedy open). */
  lastLegBreaksTies?: boolean;
  /** The race scoring system the options above were set from; the server copies its values over them on save. */
  scoringSystemId?: number | null;
}

/** The rules of a race scoring system (type CLASSIC, BRCA, ROAR or EFRA). */
export interface RaceScoringConfig {
  type: 'CLASSIC' | 'BRCA' | 'ROAR' | 'EFRA';
  bestHeatsCount: number;
  splitTiedPlaces: boolean;
  maxRaceWindowSeconds: number;
  finalLegs: number;
  legsCounted: number;
  carsPerFinal: number;
  fillTopFirst: boolean;
  winnerScoresZeroInQualifying: boolean;
  winnerScoresZeroInLegs: boolean;
  /** A driver who wins the first two A final legs sits out the third (ROAR 14.3.7); missing counts as false. */
  doubleWinnerSitsOut?: boolean;
  /** A tie on A final leg points goes to the better place in the last leg (Reedy open); missing counts as false. */
  lastLegBreaksTies?: boolean;
}

/** The rules of a championship scoring system (type PLACE_POINTS). */
export interface ChampionshipScoringConfig {
  type: 'PLACE_POINTS';
  bestX: number | null;
  bestY: number | null;
  tqBonusPoints: number;
  aFinalWinnerBonusPoints: number;
  showOverallTable: boolean;
  pointsScale: { position: number; points: number }[];
}

export type ScoringConfig = RaceScoringConfig | ChampionshipScoringConfig;

/** A saved scoring system; config is a RaceScoringConfig when kind is RACE, else a ChampionshipScoringConfig. */
export interface ScoringSystemDto {
  id: number;
  kind: 'RACE' | 'CHAMPIONSHIP';
  name: string;
  builtIn: boolean;
  config: ScoringConfig;
}

export interface ShikabaneConfig extends Pacing {
  type: 'SHIKABANE';
  heatDurationMinutes: number;
  startType: StartType;
  /** Start of a main; absent in older saved formats, which then use startType. */
  finalsStartType?: StartType;
  staggerIntervalSeconds: number;
  falseStartPenaltyPoints: number;
  zombieBonusPoints: number;
  /** Laps a heat runs for; 0 keeps the heat timed. */
  heatLaps: number;
  /** How many mains (A, B, C) follow the heats; 0 ends the event with the last heat. */
  mains: number;
  /** Cars in each main. */
  mainGridSize: number;
  /** Places of a lower main that move up into the main above it. */
  promotionSpots: number;
  /** A last-chance race for everyone not in the A main, run before it; its winner takes a place in A. */
  zombieRound: boolean;
}

export type RaceFormatConfig = TimedRaceConfig | BumpUpConfig | PointsFinalsConfig | ShikabaneConfig;

export interface EventClassDto {
  id: number;
  eventId: number | null;
  racingClassId: number | null;
  templateId: number | null;
  configSnapshot: RaceFormatConfig;
  configOverride: Record<string, unknown> | null;
  combinedRaceGroup: number | null;
  /** The template the copy came from, and whether the copy now differs from it; only on an event's class list. */
  templateName?: string | null;
  differsFromTemplate?: boolean;
  /** The format a fresh copy of the template would take today; only on an event's class list. */
  templateConfig?: RaceFormatConfig | null;
  /** Whether races exist for the class, which stops it being updated from its template. */
  hasRaces?: boolean;
}

export interface FormatUsageDto {
  events: number;
  classes: number;
  updatableClasses: number;
  /** The classes with no races yet, which can take the template again. */
  updatable: { eventId: number; eventClassId: number; eventName: string; className: string; hasOverride: boolean; differs: boolean }[];
}

export interface EventDetailDto {
  id: number;
  name: string;
  eventDate: string;
  status: EventStatus;
  trackId: number | null;
  classes: EventClassDto[];
  racehubLastImportAt: string | null;
  racehubLastRevision: number | null;
  /** True for a meeting linked to RaceHub, which may start straight from draft */
  racehubLinked: boolean;
  /** The statuses the server will accept as the next move */
  allowedTransitions: EventStatus[];
}

// Pictures an entry import named by address (#699)

export interface ImportedPhotoLink {
  kind: 'HEADSHOT' | 'CAR_PHOTO';
  /** The competitor, for a headshot */
  competitorId: number | null;
  /** The entry, for a car photo */
  entryId: number | null;
  url: string;
}

export interface ImportedPhotoItem {
  kind: ImportedPhotoLink['kind'];
  competitorId: number | null;
  entryId: number | null;
  status: 'STORED' | 'SKIPPED' | 'FAILED';
  message: string | null;
  /** The picture's address here, set only when stored */
  storedUrl: string | null;
}

export interface ImportedPhotosResult {
  stored: number;
  skipped: number;
  failed: number;
  items: ImportedPhotoItem[];
}

// RaceHub Entry Export v1 import (L7/L8)

export type RaceHubImportAction = 'CREATE' | 'UPDATE' | 'WITHDRAW' | 'UNCHANGED' | 'STALE' | 'SKIP';

export interface RaceHubImportResult {
  dryRun: boolean;
  blocked: boolean;
  applied: boolean;
  racehubEventName: string | null;
  revision: number | null;
  summary: {
    created: number;
    updated: number;
    withdrawn: number;
    unchanged: number;
    stale: number;
    skipped: number;
  };
  /** Classes whose club class id the club has not linked (or whose racing class is not in the event) */
  unmappedClasses: {
    /** The club class id; for another system, `<SOURCE>:<club class id>` */
    classKey: string;
    rcClassName: string | null;
    className: string | null;
    entryCount: number;
    /** The racing class the club linked it to earlier, when that class is not in the event yet */
    suggestedRacingClassId?: number | null;
  }[];
  errors: string[];
  warnings: string[];
  rows: {
    entryId: string;
    entryVersion: number;
    driverDisplayName: string | null;
    action: RaceHubImportAction;
    eventClassId: number | null;
    rctcEntryId: number | null;
  }[];
  /** Pictures the entries name; fetched afterwards (#699). Empty for a preview. */
  photoLinks: ImportedPhotoLink[];
  /** The race format RaceHub gave the meeting, or null when it names none */
  raceFormat?: {
    id: string;
    name: string | null;
    /** The format template the club linked to it, or null when not linked yet */
    linkedTemplateId: number | null;
    /** The day template the club linked to it for the day planner (#871), or null when not linked */
    linkedDayTemplateId: number | null;
  } | null;
}

// RC-Timing CSV import (#39, #40)

export type CsvImportGroup = 'NEW' | 'CHANGED' | 'UNCHANGED' | 'MISSING' | 'SKIPPED';

export interface CsvImportRow {
  group: CsvImportGroup;
  /** Identifies a file row; changed rows are picked for update by it */
  key: string | null;
  /** Line in the file; null for a missing entry */
  line: number | null;
  name: string | null;
  brcaNumber: number | null;
  className: string | null;
  classNumber: number | null;
  eventClassId: number | null;
  /** The entry in RCTC; missing entries are picked for withdrawal by it */
  entryId: number | null;
  primaryTransponder: string | null;
  secondaryTransponder: string | null;
  changes: { field: string; before: string | null; after: string | null }[];
  /** RC-Timing columns RCTC doesn't keep, such as Grade and Car Make */
  info: Record<string, string>;
  applied: boolean;
  reason: string | null;
}

export interface CsvImportResult {
  dryRun: boolean;
  blocked: boolean;
  applied: boolean;
  summary: {
    newEntries: number;
    changed: number;
    unchanged: number;
    missing: number;
    skipped: number;
    created: number;
    updated: number;
    withdrawn: number;
  };
  unmappedClasses: { key: string; className: string | null; classNumber: number | null; entryCount: number }[];
  errors: string[];
  warnings: string[];
  rows: CsvImportRow[];
  /** Pictures the rows name; fetched afterwards (#699). Empty for a preview. */
  photoLinks: ImportedPhotoLink[];
}

// Entry feed: an event's entries pulled from a URL (#42)
export type EntryFeedStatus = 'APPLIED' | 'UNCHANGED' | 'WAITING' | 'AUTH_FAILED' | 'FAILED';

export interface EntryFeedDto {
  url: string;
  /** The token itself is never sent back */
  tokenSaved: boolean;
  /** The saved token's last four characters, when it is long enough to show them */
  tokenHint: string | null;
  autoFetch: boolean;
  lastFetchAt: string | null;
  lastStatus: EntryFeedStatus | null;
  lastMessage: string | null;
  appliedRevision: number | null;
  /** A fetched file waits for an official to preview and confirm it */
  waiting: boolean;
  waitingRevision: number | null;
}

// The "Find RaceHub events" picker: events RaceHub has released for timing
export interface RaceHubEventOffer {
  raceHubEventId: string;
  name: string | null;
  eventDate: string | null;
  venue: string | null;
  entryCount: number | null;
  /** The RCTC event it is already linked to, or null */
  linkedEventId: number | null;
  /** When sign-up opens and closes (ISO 8601), each null when RaceHub did not say */
  bookingOpenAt: string | null;
  bookingCloseAt: string | null;
  /** Whether sign-up is open now, as RaceHub says; null when it does not */
  bookingState: 'not_open' | 'open' | 'closed' | null;
  /** When the club released the event to timing, or null when it has not */
  releasedAt: string | null;
}

/** Which RaceHub events to list: released to timing, open for sign-up, or every upcoming one */
export type RaceHubEventsView = 'ready' | 'open' | 'all';

export interface RaceHubEventsQuery {
  state: RaceHubEventsView;
  /** ISO dates, inclusive; either may be left out */
  from?: string;
  to?: string;
}

export type RaceHubAddressSource = 'SAVED' | 'SETTINGS_FILE' | 'SEPARATE' | 'NONE';

/** One line of the RaceHub "Test connection" result */
export interface RaceHubConnectionCheckDto {
  id: 'address' | 'key' | 'reach' | 'read' | 'write';
  label: string;
  state: 'PASS' | 'FAIL' | 'UNKNOWN' | 'SKIPPED';
  detail: string;
}

/** The result of "Test connection": what works and, if not, what to fix */
export interface RaceHubConnectionTestDto {
  ok: boolean;
  summary: string;
  checkedAt: string;
  /** Meetings RaceHub lists as released to timing, or null when not read */
  readyEvents: number | null;
  checks: RaceHubConnectionCheckDto[];
}

export interface RaceHubAddressDto {
  /** RaceHub's address in use, or null */
  address: string | null;
  /** The address saved here, or null when the settings file's is in use */
  savedAddress: string | null;
  source: RaceHubAddressSource;
  /** Where results are sent, or null */
  resultsUrl: string | null;
}

export interface RaceHubEventsDto {
  /** RaceHub's address in use (its host, such as https://racehub.example), or null */
  raceHubUrl: string | null;
  /** Whether the club's key is set in the settings file; the key itself is never sent */
  tokenSet: boolean;
  events: RaceHubEventOffer[];
  /** Why RaceHub could not be asked, or null */
  error: string | null;
}

/** One event's entry feed in short, for the Events list */
export interface EntryFeedSummaryDto {
  eventId: number;
  autoFetch: boolean;
  lastFetchAt: string | null;
  lastStatus: EntryFeedDto['lastStatus'];
  lastMessage: string | null;
  appliedRevision: number | null;
  waiting: boolean;
}

export interface SaveEntryFeedRequest {
  url: string;
  /** Leave out to keep the saved token; an empty string removes it */
  token?: string;
  autoFetch: boolean;
}

/** One class to settle: an existing racing class or the name of a new one, and the format if it has not run before. */
export interface ResolveRaceHubClassRequest {
  classKey: string;
  racingClassId?: number;
  createName?: string;
  templateId?: number;
}

export interface ResolvedRaceHubClassDto {
  classKey: string;
  racingClassId: number;
  /** Null when the class was only linked, not put in an event */
  eventClassId: number | null;
  racingClassCreated: boolean;
}

/** One class of the club's as RaceHub lists it, with the racing class it is linked to. */
export interface RaceHubClassDto {
  /** The club class id, the same value an Entry Export carries as club_class_id */
  id: string;
  name: string | null;
  rcClassName: string | null;
  /** False once the club stops offering it; old meetings still use it */
  active: boolean;
  linkedRacingClassId: number | null;
  /** The one racing class with the same name, offered for an unlinked class */
  suggestedRacingClassId: number | null;
}

export interface RaceHubClassesDto {
  classes: RaceHubClassDto[];
  /** Why RaceHub could not be asked, or null */
  error: string | null;
  /** RaceHub's address in use, or null */
  raceHubUrl: string | null;
  /** Whether the club's key is set in the settings file; the key itself is never sent */
  tokenSet: boolean;
}

/** One club class to link for the whole club: an existing racing class or the name of a new one. */
export interface LinkRaceHubClassRequest {
  clubClassId: string;
  racingClassId?: number;
  createName?: string;
}

/** One race format of the club's as RaceHub lists it, with the format template it is linked to. */
export interface RaceHubFormatDto {
  id: string;
  name: string | null;
  active: boolean;
  linkedTemplateId: number | null;
}

export interface RaceHubFormatsDto {
  formats: RaceHubFormatDto[];
  /** Why RaceHub could not be asked, or null */
  error: string | null;
}

/** Links a RaceHub race format to a format template for the whole club; a null `templateId` removes the link. */
export interface LinkRaceHubFormatRequest {
  formatId: string;
  templateId: number | null;
}

/** A per-meeting mapping, used by the RC-Timing CSV import only. */
export interface RaceHubClassMappingDto {
  racehubEventClassId: string;
  eventClassId: number;
}

/** How many changes to ask for at a time; a shorter page than this is the last one. */
export const OFFICIAL_CHANGES_PAGE_SIZE = 50;

export interface EntryHistoryItem {
  at: string;
  actor: string | null;
  summary: string;
  reason: string | null;
}

export interface AdminEntryDto {
  id: number;
  competitorId: number | null;
  displayName: string | null;
  transponderNumber: string | null;
  secondaryTransponderNumber: string | null;
  /** The imported file's numbers where they differ from a transponder swapped on the day (#50) */
  importedTransponderNumber: string | null;
  importedSecondaryTransponderNumber: string | null;
  status: 'PENDING' | 'CONFIRMED' | 'WITHDRAWN';
  submittedAt: string;
  withdrawnAt: string | null;
  /** Optional third and fourth transponders (#482) */
  thirdTransponderNumber?: string | null;
  fourthTransponderNumber?: string | null;
  /** Every number the entry races on, primary first, however many (#1177) */
  transponders?: string[];
}

export interface CreateEventRequest {
  name: string;
  eventDate: string;
  trackId: number | null;
}

export interface UpdateEventRequest {
  name: string;
  eventDate: string;
  trackId: number | null;
}

export interface TransitionEventRequest {
  targetStatus: EventStatus;
}

export interface ClassFinalsConfigDto {
  eventClassId: number;
  finalsCount: number | null;
}

export interface GenerateRoundsRequest {
  practiceRoundsCount: number;
  qualifyingRoundsCount: number;
  maxCarsPerHeat: number;
  minCarsPerHeat: number;
  classFinalsConfigs: ClassFinalsConfigDto[];
}

export interface AddEventClassRequest {
  racingClassId: number;
  templateId: number;
}

export interface ChangeEventClassFormatRequest {
  templateId: number;
}

export interface UpdateEventClassOverrideRequest {
  override: Record<string, unknown>;
}

export interface CombineClassesRequest {
  eventClassIds: number[];
}

export interface WithdrawEntryRequest {
  reason: string;
}

export interface RacingClassDto {
  id: number;
  name: string;
  description: string | null;
  /** The colour the club picked for the class as #rrggbb, or null for none (#482). */
  colour?: string | null;
  /** The format template the class was last entered with, or null when it never was. */
  lastTemplateId?: number | null;
}

export type RacingClassInput = { name: string; description: string | null; colour: string | null };

export interface RaceFormatTemplateDto {
  id: number;
  name: string;
  config: RaceFormatConfig;
}

export interface TrackLapThresholdDto {
  id: number;
  /** Null for the track's default, which applies to every class without its own. */
  racingClassId: number | null;
  racingClassName: string | null;
  minLapMs: number;
  maxLastLapMs: number | null;
}

export interface TrackDto {
  id: number;
  name: string;
  venueNotes: string | null;
  trackLength: number | null;
  /** Seconds a car takes from the start line to the timing loop; 0 when the loop is at the line. */
  startLineToLoopSeconds?: number;
  lapThresholds?: TrackLapThresholdDto[];
}

/** A split-loop decoder (#672). {@code state} is CONNECTED, RECONNECTING or DISCONNECTED. */
export interface SplitDecoderDto {
  id: number;
  name: string;
  host: string;
  port: number;
  splitNumber: number;
  clockOffsetMs: number;
  enabled: boolean;
  state: 'CONNECTED' | 'RECONNECTING' | 'DISCONNECTED';
}

export type SplitDecoderInput = Omit<SplitDecoderDto, 'id' | 'state'>;

/** What is sent to create or change a track; its lap limits are saved separately. */
export type TrackInput = Pick<TrackDto, 'name' | 'venueNotes' | 'trackLength' | 'startLineToLoopSeconds'>;

/** The track-wide lap limits in seconds, or null for none. The longest wait needs a shortest lap as well. */
export interface DefaultLapLimits {
  minLapSeconds: number | null;
  maxLastLapSeconds: number | null;
}

export interface ChampionshipDto {
  id: number;
  name: string;
  bestXFromYX: number | null;
  bestXFromYY: number | null;
  tqBonusPoints: number;
  afinalWinnerBonusPoints: number;
  /** Also rank every class together in an overall table. */
  showOverallTable: boolean;
}

export interface ChampionshipClassDto {
  id: number;
  championshipId: number;
  racingClassId: number;
  bestXFromYX: number | null;
  bestXFromYY: number | null;
}

export interface ChampionshipEventLinkDto {
  id: number;
  championshipId: number;
  eventId: number;
  roundNumber: number;
}

export interface PointsScaleEntryDto {
  position: number;
  points: number;
}

export interface ChampionshipExclusionDto {
  id: number;
  championshipId: number;
  /** Competitor id. */
  driverId: number;
  eventId: number;
  reason: string;
  /** User id of the official who recorded it. */
  createdBy: number;
  /** That official's name; null if the account has been removed. */
  createdByName: string | null;
  createdAt: string;
}

export interface ChampionshipDetailDto extends ChampionshipDto {
  classes: ChampionshipClassDto[];
  events: ChampionshipEventLinkDto[];
  pointsScale: PointsScaleEntryDto[];
  /** The category tags the standings are also split by, in display order (#494). */
  splitCategories?: string[];
}

export interface RoundResultDto {
  roundNumber: number;
  eventId: number;
  eventName: string;
  position: number;
  points: number;
  excluded: boolean;
  dropped: boolean;
}

export interface StandingsRowDto {
  /** Competitor id; exclusions use the same id. */
  driverId: number;
  displayName: string;
  racingClassId: number;
  totalPoints: number;
  /** Place in the class; drivers level on points and countback share one. */
  position: number;
  rounds: RoundResultDto[];
  /** The category tag of a split table (Junior, Vet and so on); absent for the class and overall tables (#494). */
  category?: string | null;
}

export interface CreateWalkInEntryRequest {
  eventId: number;
  eventClassId: number;
  /** An existing competitor, or leave out and give competitorName for a new one. */
  competitorId?: number;
  competitorName?: string;
  /**
   * Say that a typed name is a different person from an existing driver of the same name. Without
   * it, such a name is refused with a 409 listing the matches (#123).
   */
  confirmNewCompetitor?: boolean;
  primaryTransponder: string;
  secondaryTransponder?: string;
  thirdTransponder?: string;
  fourthTransponder?: string;
}

export interface CreateWalkInEntryResult {
  entry: { id: number; status: string; transponderNumberSnapshot: string };
  /** The driver the entry is for, to enter them in another class. */
  competitorId: number;
  warnings: string[];
}

export interface CompetitorSummaryDto {
  id: number;
  displayName: string;
  brcaNumber: string | null;
  homeClub: string | null;
  /** The admin's override for how the name is said aloud; null means none (#119). */
  spokenName: string | null;
  /** What the announcer says: the spoken name, else the display name tidied for speech (#120). */
  speechName: string;
  /** How the name is shown on public screens and in the live feed (#265). */
  nameVisibility: NameVisibility;
  /** The category tags the driver holds, such as Junior, Vet or F-Grade (#494). */
  categories?: string[];
}

/** One number in a competitor's transponder list: their whole history with it, in use or not (#1177). */
export interface KnownTransponderDto {
  transponderNumber: string;
  label: string | null;
  source: 'ENTRY' | 'IMPORT' | 'PRACTICE' | 'MANUAL';
  /** False when the driver no longer uses it: kept as history, not used to name cars */
  active: boolean;
  firstSeenAt: string;
  lastSeenAt: string;
}

/** One recorded change to a competitor: when, who, and the spoken name before and after (null means none). */
export interface CompetitorChangeDto {
  at: string;
  by: string;
  action: string;
  before: string | null;
  after: string | null;
}

/** Competitors that may be one person entered twice (#123). */
export interface CompetitorDuplicateGroupDto {
  reason: string;
  competitors: CompetitorSummaryDto[];
}

/** The transponder numbers on a competitor's most recent entry; each is null when not set. */
export interface CompetitorTransponders {
  primaryTransponder: string | null;
  secondaryTransponder: string | null;
  thirdTransponder: string | null;
  fourthTransponder: string | null;
  /** Every number, in order, however many (#1177) */
  transponders?: string[];
}

/** SHOW the full name, INITIALS only, or HIDE it (#265). */
export type NameVisibility = 'SHOW' | 'INITIALS' | 'HIDE';

export interface CompetitorMergeSide {
  id: number;
  displayName: string;
  brcaNumber: string | null;
  homeClub: string | null;
  spokenName: string | null;
  externalSource: string | null;
  entries: number;
}

/** What merging a duplicate into the competitor to keep would do (#123). */
export interface CompetitorMergePreview {
  keep: CompetitorMergeSide;
  duplicate: CompetitorMergeSide;
  entriesToMove: number;
  eventsAffected: number;
  exclusionsToMove: number;
  resultingSpokenName: string | null;
  resultingExternalSource: string | null;
  warnings: string[];
  /** Reasons the merge can't go ahead. */
  blockers: string[];
  canMerge: boolean;
}

export interface CompetitorMergeResult {
  keptCompetitorId: number;
  entriesMoved: number;
  exclusionsMoved: number;
}

/** Counts of what anonymising a competitor changed (#263). */
export interface CompetitorAnonymiseResult {
  competitorId: number;
  entries: number;
  resultSnapshots: number;
  exportPayloads: number;
  competitorHistoryRows: number;
  entryHistoryRows: number;
  auditRows: number;
}

export interface ClubProfileDto {
  id: number;
  name: string;
  email: string | null;
  phone: string | null;
  websiteUrl: string | null;
  latitude: number | null;
  longitude: number | null;
  timezone: string;
  logoUrl: string | null;
}

export interface UpdateClubProfileRequest {
  name: string;
  email: string | null;
  phone: string | null;
  websiteUrl: string | null;
  latitude: number | null;
  longitude: number | null;
  timezone: string;
}

export interface BackupFileDto {
  name: string;
  sizeBytes: number;
  createdAt: string;
  /** manual, nightly or day-close */
  reason: string;
}

export interface BackupsDto {
  /** The folder backups are written to, as the server sees it */
  directory: string;
  backups: BackupFileDto[];
}

// API tokens for outside tools (#750)
export type ApiTokenScope = 'READ' | 'SCREEN_MESSAGE' | 'AUDIO_ANNOUNCE';

export interface ApiTokenDto {
  id: number;
  name: string;
  /** The first characters of the token, to tell tokens apart; never the token. */
  prefix: string;
  scopes: ApiTokenScope[];
  createdAt: string;
  expiresAt: string | null;
  lastUsedAt: string | null;
  revokedAt: string | null;
}

export interface CreateApiTokenRequest {
  name: string;
  scopes: ApiTokenScope[];
  /** ISO instant, or null for a token that does not expire. */
  expiresAt: string | null;
}

export interface CreatedApiTokenDto {
  token: ApiTokenDto;
  /** The token itself: shown once, when it is made, and never again. */
  value: string;
}

// Officials (#61)
export type OfficialRole = 'ADMIN' | 'RACE_DIRECTOR' | 'REFEREE' | 'SCRUTINEER';

export interface OfficialDto {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  roles: OfficialRole[];
  enabled: boolean;
  disabledAt: string | null;
  createdAt: string;
}

export type OfficialAction = 'ADDED' | 'ROLES_CHANGED' | 'PASSWORD_SET' | 'DISABLED' | 'ENABLED';

export interface OfficialChangeDto {
  id: number;
  at: string;
  officialId: number;
  officialName: string;
  action: OfficialAction;
  detail: string | null;
  actorId: number | null;
  /** Null when the change came from the laptop's command line */
  actorName: string | null;
}

export interface AddOfficialRequest {
  email: string;
  firstName: string;
  lastName: string;
  password: string;
  roles: OfficialRole[];
}

// Results sent to RaceHub (#27)
export type ResultsExportStatus = 'QUEUED' | 'FAILED' | 'SENT' | 'SUPERSEDED';
/** Where the club publishes results (#319); SITE is the results site, not built yet */
export type ResultsPublishTarget = 'NONE' | 'RACEHUB' | 'SITE' | 'BOTH';
export type ResultsExportReason = 'RACE_FINISHED' | 'CORRECTION' | 'DAY_CLOSE';

export interface ResultsExportRowDto {
  id: number;
  eventId: number;
  eventName: string;
  revision: number;
  reason: ResultsExportReason;
  status: ResultsExportStatus;
  attempts: number;
  nextAttemptAt: string;
  lastError: string | null;
  createdAt: string;
  sentAt: string | null;
}

export interface ResultsExportsDto {
  /** Whether the RaceHub address and key are both set; without them, exports wait in the queue */
  sendingEnabled: boolean;
  /** Where results are sent, below RaceHub's address; null when no address is set */
  resultsUrl: string | null;
  /** RaceHub's address in use, or null */
  raceHubUrl: string | null;
  /** Where it comes from: set on the RaceHub page, the settings file, the older separate addresses, or nowhere */
  addressSource: RaceHubAddressSource;
  /** What is still needed before anything is sent */
  missingSettings: string[];
  /** Where the RaceHub key comes from: pasted here, the settings file, or not set */
  keySource: 'SAVED' | 'SETTINGS_FILE' | 'NONE';
  /** Where results are published now: the club's choice, else the default */
  publishTarget: ResultsPublishTarget;
  /** The club's choice, or null when it has not made one */
  chosenTarget: ResultsPublishTarget | null;
  /** Newest first */
  exports: ResultsExportRowDto[];
}

// ── API client ─────────────────────────────────────────────────────────────

/** {@code customised}: whether {@code text} is the club's own, or the default */
export interface PrivacyNoticeEditDto {
  text: string;
  customised: boolean;
}

/** The club's live timing thresholds, in milliseconds except the lap count (#505); see the Club page for what each does */
export interface LiveTimingSettingsDto {
  battleGapMs: number;
  battleTrendMsPerLap: number;
  battleFastMsPerLap: number;
  battleHoldLaps: number;
  closeGapMs: number;
  lateMarginMs: number;
  /** Cut times to hundredths of a second (truncated, never rounded) instead of showing the decoder's thousandths. */
  truncateToHundredths: boolean;
  /** Suggest who owns an unknown transponder in race control (#836); on unless the club switches it off. */
  transponderHints: boolean;
  /** Milliseconds within which a hand tap repeating a decoder passing or an earlier tap is dropped (#956); 0 never drops one. */
  manualDuplicateWindowMs: number;
  /** The club's shortest lap that counts, in milliseconds (#1193); 0 is off. */
  minLapMs: number;
  /** Row icons switched off on race control and the boards (#696): pace, flying, lap, close, lapped, penalty, signal. */
  hiddenRowIcons: string[];
}

/** The HTTPS state (#503): the addresses, the hosts the certificate covers, and when the certificates run out (UTC ISO) */
/** One part of a club settings file: what it is and whether importing it would change anything (#510) */
export interface SettingsSectionDto {
  name: string;
  summary: string;
  changes: boolean;
}

export interface TlsStatusDto {
  enabled: boolean;
  port: number;
  urls: string[];
  names: string[];
  caExpires: string | null;
  serverExpires: string | null;
  /** The CA's SHA-256 fingerprint, to check a downloaded file against */
  caFingerprint: string | null;
  /** What the settings file says for the next start (#510) */
  switchedOn: boolean;
  configuredPort: number;
  /** The file differs from what is running, so the app must be restarted */
  restartNeeded: boolean;
}

/**
 * A day template (#871): a saved day plan to start an event's plan from. The list answers the counts with
 * {@code body} null; reading one also gives its plan.
 */
export interface DayTemplateDto {
  id: number;
  name: string;
  description: string | null;
  dayCount: number;
  spanCount: number;
  groupCount: number;
  createdAt: string;
  updatedAt: string;
  body: unknown | null;
}

/** What applying a template did: the days the plan now has, and template classes the event does not enter. */
export interface AppliedDayTemplateDto {
  dayCount: number;
  skippedClasses: number;
}

/** One class group of a span in the day planner (#873); `rules` is the group's race format, or null for none yet. */
export interface DayPlanGroupDto {
  id?: number | null;
  name: string;
  rounds: number;
  /** True to race the group's classes in shared, mixed heats; false gives each class its own heats and result. */
  mixClasses: boolean;
  eventClassIds: number[];
  rules: RaceFormatConfig | null;
}

/** What a new day-planner span starts with (`GET /admin/day-plan-defaults`): the pause between races in seconds, and each type's window in minutes. */
export interface DayPlanDefaultsDto {
  gapSeconds: number;
  spans: { type: DaySpanType; windowMinutes: number }[];
}

/** The numbers the round generator starts from (`GET /admin/events/{id}/round-defaults`); the generate call checks what it is finally given. */
export interface RoundDefaultsDto {
  practiceRoundsCount: number;
  qualifyingRoundsCount: number;
  maxCarsPerHeat: number;
  minCarsPerHeat: number;
  classes: { eventClassId: number; finalsCount: number; staggerIntervalSeconds: number }[];
  /** Where each starting number came from, in words (#1030). */
  practiceRoundsSource?: string;
  qualifyingRoundsSource?: string;
  maxCarsPerHeatSource?: string;
}

export type DaySpanType = 'FREE_PRACTICE' | 'SEEDED_PRACTICE' | 'QUALIFYING' | 'FINALS' | 'ONE_OFF' | 'BREAK';

export interface DayPlanSpanDto {
  id?: number | null;
  type: DaySpanType;
  name: string | null;
  windowMinutes: number;
  gapSeconds: number;
  interlaced: boolean;
  autoAdvance: boolean;
  countEarlierDays: boolean;
  /** Practice spans only: own heat length in minutes; null uses the class rules. */
  heatMinutes?: number | null;
  /** Practice spans only: own start type; null uses the class rules. */
  startType?: StartType | null;
  /** Seeded practice only: false makes it a timed practice whose results do not seed qualifying. Missing means true. */
  seedsQualifying?: boolean;
  /** True keeps the window up to date from the entries and formats each time the planner opens. Missing means false. */
  autoLength?: boolean;
  groups: DayPlanGroupDto[];
}

/** One line of a span's estimate: what a class (or a mixed group) adds, and the working in words. */
export interface SpanEstimateLineDto {
  eventClassIds: number[];
  entries: number;
  races: number;
  raceMinutes: number;
  minutes: number;
  working: string;
}

/** A span's suggested length in minutes, gaps included; `minutes` is null for a span that is not measured. */
export interface SpanEstimateDto {
  minutes: number | null;
  gapMinutes: number;
  lines: SpanEstimateLineDto[];
}

export interface DayPlanEstimateDto {
  /** One per span of the plan sent, in plan order across the days. */
  spans: SpanEstimateDto[];
}

export interface DayPlanDayDto {
  dayNumber?: number;
  planDate: string | null;
  /** Minutes after midnight. */
  startMinute: number;
  spans: DayPlanSpanDto[];
}

/** One group's heats as arranged on the review screen: entry ids per heat in car order, for the group of a span. */
export interface HeatLineupDto {
  spanId: number;
  eventClassId: number;
  heats: number[][];
}

/** What generating would make (#885): each span's groups with the cars in each heat, and things worth a look. */
export interface GeneratePreviewDto {
  runOrderExists: boolean;
  spans: {
    spanId: number;
    groups: {
      eventClassId: number | null;
      eventClassIds: number[];
      rounds: number;
      startType: StartType | null;
      /** Cars in each heat, in heat order; empty for a finals span. */
      heatSizes: number[];
      /** Who is in each heat, in car order; empty for a finals span. */
      heats: { entryId: number; name: string }[][];
    }[];
  }[];
  checks: { kind: 'EMPTY_GROUP' | 'NO_ENTRIES' | 'SMALL_HEAT' | 'NOTHING_TO_GENERATE'; spanId: number | null; eventClassIds: number[] }[];
}

/** An event's day plan with what is still missing from it, in words (#873). */
export interface DayPlanDto {
  eventId: number;
  days: DayPlanDayDto[];
  problems: string[];
  /** The race format each event class runs to, by event class id; the planner edits it and saves it back. */
  classFormats: Record<number, RaceFormatConfig>;
}

/** One feature in test behind an admin switch (#886). */
export interface ExperimentalFeatureDto {
  key: string;
  label: string;
  description: string;
  enabled: boolean;
}

/** The features in test and whether each is on (#886). Empty when nothing is in test, which hides the menu entry. */
export interface ExperimentalSettingsDto {
  features: ExperimentalFeatureDto[];
}

/** How long personal data is kept (#262): refused sign-ins, other audit rows (0 keeps them for ever). */
export interface RetentionPolicyDto {
  failedSignInDays: number;
  auditDays: number;
  runOnStartup: boolean;
}

/** One audit log row (#138); `before` and `after` are the stored JSON, or null. */
export interface AuditEntryDto {
  id: number;
  at: string;
  actorUserId: number | null;
  actor: string | null;
  source: string | null;
  action: string;
  entityType: string | null;
  entityId: string | null;
  eventId: number | null;
  raceId: number | null;
  summary: string | null;
}

/** One page of the audit log, newest first. */
export interface AuditPageDto {
  entries: AuditEntryDto[];
  total: number;
  page: number;
  size: number;
}

/** Filters for the audit log; each one given must match. */
export interface AuditFilterParams {
  entityType?: string;
  action?: string;
  eventId?: number;
}

export const adminApi = {
  // RaceHub import. A blocked import answers 422 with the same preview body, so return it.
  importRaceHubEntries: (eventId: number, exportDocument: unknown, dryRun: boolean) =>
    api
      .post<RaceHubImportResult>(
        `/api/v1/admin/events/${eventId}/racehub-import`,
        exportDocument,
        { params: { dryRun }, validateStatus: s => (s >= 200 && s < 300) || s === 422 },
      )
      .then(r => r.data),

  // RC-Timing CSV import. Without dryRun, creates the new rows and applies only the picked updates
  // and withdrawals. A blocked import answers 422 with the same preview body, so return it.
  importCsvEntries: (eventId: number, file: File, dryRun: boolean, update: string[] = [], withdraw: number[] = []) => {
    const form = new FormData();
    form.append('file', file);
    update.forEach(key => form.append('update', key));
    withdraw.forEach(id => form.append('withdraw', String(id)));
    return api
      .post<CsvImportResult>(`/api/v1/admin/events/${eventId}/csv-import`, form, {
        params: { dryRun },
        validateStatus: s => (s >= 200 && s < 300) || s === 422,
      })
      .then(r => r.data);
  },

  // Fetches the pictures an import named (#699). Failures come back per picture, so this is 200 even if none work.
  importPhotos: (eventId: number, links: ImportedPhotoLink[], replaceExisting: boolean) =>
    api
      .post<ImportedPhotosResult>(`/api/v1/admin/events/${eventId}/photo-import`, { links, replaceExisting })
      .then(r => r.data),

  // Driver pictures and sponsors (#520): a competitor's headshot and sponsors, an entry's car photo.
  getCompetitorMedia: (competitorId: number) =>
    api.get<CompetitorMediaDto>(`/api/v1/admin/competitors/${competitorId}/media`).then(r => r.data),
  setCompetitorSponsors: (competitorId: number, names: string[]) =>
    api.put<CompetitorMediaDto>(`/api/v1/admin/competitors/${competitorId}/media/sponsors`, { names }).then(r => r.data),
  uploadHeadshot: (competitorId: number, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return api
      .put<CompetitorMediaDto>(`/api/v1/admin/competitors/${competitorId}/media/headshot`, fd, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      .then(r => r.data);
  },
  deleteHeadshot: (competitorId: number) =>
    api.delete<CompetitorMediaDto>(`/api/v1/admin/competitors/${competitorId}/media/headshot`).then(r => r.data),
  getCarPhoto: (entryId: number) =>
    api.get<{ url: string | null }>(`/api/v1/admin/entries/${entryId}/car-photo`).then(r => r.data.url),
  uploadCarPhoto: (entryId: number, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return api
      .put<{ url: string | null }>(`/api/v1/admin/entries/${entryId}/car-photo`, fd, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      .then(r => r.data.url);
  },
  deleteCarPhoto: (entryId: number) =>
    api.delete(`/api/v1/admin/entries/${entryId}/car-photo`).then(() => undefined),
  getCarColours: (entryId: number) =>
    api.get<{ colours: string[] }>(`/api/v1/admin/entries/${entryId}/car-colours`).then(r => r.data.colours),
  setCarColours: (entryId: number, colours: string[]) =>
    api.put<{ colours: string[] }>(`/api/v1/admin/entries/${entryId}/car-colours`, { colours }).then(r => r.data.colours),

  // Event sponsors (#518): name, optional logo, display order.
  listSponsors: (eventId: number) =>
    api.get<SponsorDto[]>(`/api/v1/admin/events/${eventId}/sponsors`).then(r => r.data),
  addSponsor: (eventId: number, name: string) =>
    api.post<SponsorDto>(`/api/v1/admin/events/${eventId}/sponsors`, { name }).then(r => r.data),
  renameSponsor: (eventId: number, id: number, name: string) =>
    api.put<SponsorDto>(`/api/v1/admin/events/${eventId}/sponsors/${id}`, { name }).then(r => r.data),
  deleteSponsor: (eventId: number, id: number) =>
    api.delete(`/api/v1/admin/events/${eventId}/sponsors/${id}`).then(() => undefined),
  orderSponsors: (eventId: number, ids: number[]) =>
    api.put<SponsorDto[]>(`/api/v1/admin/events/${eventId}/sponsors/order`, { ids }).then(r => r.data),
  uploadSponsorLogo: (eventId: number, id: number, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return api
      .put<SponsorDto>(`/api/v1/admin/events/${eventId}/sponsors/${id}/logo`, fd, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      .then(r => r.data);
  },

  // Entry feed (#42). No feed answers 204, returned as null.
  getEntryFeed: (eventId: number) =>
    api
      .get<EntryFeedDto | ''>(`/api/v1/admin/events/${eventId}/entry-feed`)
      .then(r => (r.status === 204 || !r.data ? null : r.data)),

  saveEntryFeed: (eventId: number, request: SaveEntryFeedRequest) =>
    api.put<EntryFeedDto>(`/api/v1/admin/events/${eventId}/entry-feed`, request).then(r => r.data),

  deleteEntryFeed: (eventId: number) =>
    api.delete(`/api/v1/admin/events/${eventId}/entry-feed`).then(() => undefined),

  /** Fetches now. Failures come back in the feed's status rather than as an error. */
  fetchEntryFeed: (eventId: number) =>
    api.post<EntryFeedDto>(`/api/v1/admin/events/${eventId}/entry-feed/fetch`).then(r => r.data),

  /** "Update from RaceHub": fetches now with the automatic poll's rules (a clean revision is imported). */
  updateEntryFeed: (eventId: number) =>
    api.post<EntryFeedDto>(`/api/v1/admin/events/${eventId}/entry-feed/update`).then(r => r.data),

  entryFeedSummaries: () => api.get<EntryFeedSummaryDto[]>('/api/v1/admin/entry-feeds').then(r => r.data),

  previewEntryFeed: (eventId: number) =>
    api.post<RaceHubImportResult>(`/api/v1/admin/events/${eventId}/entry-feed/preview`).then(r => r.data),

  // A blocked import answers 422 with the same preview body, so return it.
  applyEntryFeed: (eventId: number) =>
    api
      .post<RaceHubImportResult>(`/api/v1/admin/events/${eventId}/entry-feed/apply`, undefined, {
        validateStatus: s => (s >= 200 && s < 300) || s === 422,
      })
      .then(r => r.data),

  listRaceHubClassMappings: (eventId: number) =>
    api
      .get<RaceHubClassMappingDto[]>(`/api/v1/admin/events/${eventId}/racehub-class-mappings`)
      .then(r => r.data),

  /** Links classes club-wide and adds them to the event with their last format. */
  resolveRaceHubClasses: (eventId: number, requests: ResolveRaceHubClassRequest[]) =>
    api
      .post<ResolvedRaceHubClassDto[]>(`/api/v1/admin/events/${eventId}/racehub-class-links`, requests)
      .then(r => r.data),

  replaceRaceHubClassMappings: (eventId: number, mappings: RaceHubClassMappingDto[]) =>
    api
      .put<RaceHubClassMappingDto[]>(`/api/v1/admin/events/${eventId}/racehub-class-mappings`, mappings)
      .then(r => r.data),

  // Events
  listEvents: () =>
    api.get<AdminEventListDto[]>('/api/v1/admin/events').then(r => r.data),

  getEvent: (id: number) =>
    api.get<EventDetailDto>(`/api/v1/admin/events/${id}`).then(r => r.data),

  /** The numbers the round generator starts from for this event, worked out by the server from its classes' formats. */
  getRoundDefaults: (id: number) =>
    api.get<RoundDefaultsDto>(`/api/v1/admin/events/${id}/round-defaults`).then(r => r.data),

  createEvent: (body: CreateEventRequest) =>
    api.post<EventDetailDto>('/api/v1/admin/events', body).then(r => r.data),

  updateEvent: (id: number, body: UpdateEventRequest) =>
    api.put<EventDetailDto>(`/api/v1/admin/events/${id}`, body).then(r => r.data),

  transitionEvent: (id: number, targetStatus: EventStatus) =>
    api
      .post<EventDetailDto>(`/api/v1/admin/events/${id}/transition`, { targetStatus })
      .then(r => r.data),

  generateRounds: (id: number, body: GenerateRoundsRequest) =>
    api
      .post<void>(`/api/v1/admin/events/${id}/generate-rounds`, body)
      .then(r => r.data),

  regenerateRounds: (id: number, body: GenerateRoundsRequest) =>
    api
      .post<void>(`/api/v1/admin/events/${id}/regenerate-rounds`, body)
      .then(r => r.data),

  // Event classes

  addEventClass: (eventId: number, body: AddEventClassRequest) =>
    api
      .post<EventClassDto>(`/api/v1/admin/events/${eventId}/classes`, body)
      .then(r => r.data),

  removeEventClass: (eventId: number, classId: number, withdrawEntries = false) =>
    api
      .delete(`/api/v1/admin/events/${eventId}/classes/${classId}`, { params: { withdrawEntries } })
      .then(() => undefined),

  changeEventClassFormat: (eventId: number, classId: number, body: ChangeEventClassFormatRequest) =>
    api
      .put<EventClassDto>(`/api/v1/admin/events/${eventId}/classes/${classId}/format`, body)
      .then(r => r.data),

  updateEventClassFromTemplate: (eventId: number, classId: number, keepOverrides: boolean) =>
    api
      .post<EventClassDto>(`/api/v1/admin/events/${eventId}/classes/${classId}/update-from-template`, { keepOverrides })
      .then(r => r.data),

  updateOverrides: (eventId: number, classId: number, override: Record<string, unknown>) =>
    api
      .put<EventClassDto>(
        `/api/v1/admin/events/${eventId}/classes/${classId}/overrides`,
        { override }
      )
      .then(r => r.data),

  combineClasses: (eventId: number, eventClassIds: number[]) =>
    api
      .post<EventClassDto[]>(`/api/v1/admin/events/${eventId}/classes/combine`, {
        eventClassIds,
      })
      .then(r => r.data),

  // Racing classes
  listRacingClasses: () =>
    api.get<RacingClassDto[]>('/api/v1/admin/classes').then(r => r.data),
  racingClasses: {
    create: (body: RacingClassInput) =>
      api.post<RacingClassDto>('/api/v1/admin/classes', body).then(r => r.data),
    update: (id: number, body: RacingClassInput) =>
      api.put<RacingClassDto>(`/api/v1/admin/classes/${id}`, body).then(r => r.data),
    delete: (id: number) => api.delete(`/api/v1/admin/classes/${id}`).then(r => r.data),
  },

  // Entries
  listEntriesForClass: (eventId: number, classId: number) =>
    api
      .get<AdminEntryDto[]>(
        `/api/v1/admin/entries/events/${eventId}/classes/${classId}`
      )
      .then(r => r.data),

  createWalkInEntry: (body: CreateWalkInEntryRequest) =>
    api.post<CreateWalkInEntryResult>('/api/v1/admin/entries', body).then(r => r.data),

  /** What has happened to one entry, oldest first (admins only). */
  entryHistory: (entryId: number) =>
    api.get<EntryHistoryItem[]>(`/api/v1/admin/entries/${entryId}/history`).then(r => r.data),

  withdrawEntry: (entryId: number, reason: string) =>
    api
      .post(`/api/v1/admin/entries/${entryId}/withdraw`, { reason })
      .then(r => r.data),

  // Championships
  championships: {
    list: () =>
      api.get<ChampionshipDto[]>('/api/v1/admin/championships').then(r => r.data),
    get: (id: number) =>
      api.get<ChampionshipDetailDto>(`/api/v1/admin/championships/${id}`).then(r => r.data),
    create: (body: Omit<ChampionshipDto, 'id'>) =>
      api.post<ChampionshipDto>('/api/v1/admin/championships', body).then(r => r.data),
    update: (id: number, body: Omit<ChampionshipDto, 'id'>) =>
      api.put<ChampionshipDto>(`/api/v1/admin/championships/${id}`, body).then(r => r.data),
    addClass: (id: number, body: { racingClassId: number; bestXFromYX: number | null; bestXFromYY: number | null }) =>
      api.post<ChampionshipClassDto>(`/api/v1/admin/championships/${id}/classes`, body).then(r => r.data),
    removeClass: (id: number, racingClassId: number) =>
      api.delete(`/api/v1/admin/championships/${id}/classes/${racingClassId}`),
    linkEvent: (id: number, body: { eventId: number; roundNumber: number }) =>
      api.post<ChampionshipEventLinkDto>(`/api/v1/admin/championships/${id}/events`, body).then(r => r.data),
    unlinkEvent: (id: number, eventId: number) =>
      api.delete(`/api/v1/admin/championships/${id}/events/${eventId}`),
    /** Sets the category tags the standings are also split by; an empty list means no splits (#494). */
    setSplitCategories: (id: number, categories: string[]) =>
      api.put<ChampionshipDto>(`/api/v1/admin/championships/${id}/split-categories`, { categories })
        .then(r => r.data),
    applyScoringSystem: (id: number, systemId: number) =>
      api.post<ChampionshipDto>(`/api/v1/admin/championships/${id}/scoring-system/${systemId}`).then(r => r.data),
    replacePointsScale: (id: number, entries: PointsScaleEntryDto[]) =>
      api.put<PointsScaleEntryDto[]>(`/api/v1/admin/championships/${id}/points-scale`, { entries }).then(r => r.data),
    listExclusions: (id: number) =>
      api.get<ChampionshipExclusionDto[]>(`/api/v1/admin/championships/${id}/exclusions`).then(r => r.data),
    createExclusion: (id: number, body: { driverId: number; eventId: number; reason: string }) =>
      api.post<ChampionshipExclusionDto>(`/api/v1/admin/championships/${id}/exclusions`, body).then(r => r.data),
    deleteExclusion: (id: number, exclusionId: number) =>
      api.delete(`/api/v1/admin/championships/${id}/exclusions/${exclusionId}`),
    getStandings: (id: number) =>
      api.get<StandingsRowDto[]>(`/api/v1/admin/championships/${id}/standings`).then(r => r.data),
  },

  // Club profile
  club: {
    getProfile: () =>
      api.get<ClubProfileDto>('/api/v1/admin/club/profile').then(r => r.data),
    updateProfile: (body: UpdateClubProfileRequest) =>
      api.put<ClubProfileDto>('/api/v1/admin/club/profile', body).then(r => r.data),
    getPrivacyNotice: () =>
      api.get<PrivacyNoticeEditDto>('/api/v1/admin/club/privacy-notice').then(r => r.data),
    /** A blank text goes back to the default notice */
    setPrivacyNotice: (text: string) =>
      api.put<PrivacyNoticeEditDto>('/api/v1/admin/club/privacy-notice', { text }).then(r => r.data),
    getLiveTimingSettings: () =>
      api.get<LiveTimingSettingsDto>('/api/v1/admin/club/live-timing-settings').then(r => r.data),
    setLiveTimingSettings: (settings: LiveTimingSettingsDto) =>
      api.put<LiveTimingSettingsDto>('/api/v1/admin/club/live-timing-settings', settings).then(r => r.data),
    getTls: () => api.get<TlsStatusDto>('/api/v1/admin/tls').then(r => r.data),
    /** A new server certificate from the same CA: devices need do nothing */
    regenerateTlsServer: () => api.post<TlsStatusDto>('/api/v1/admin/tls/regenerate-server').then(r => r.data),
    /** A new CA: every device must install it again */
    regenerateTlsCa: () => api.post<TlsStatusDto>('/api/v1/admin/tls/regenerate-ca').then(r => r.data),
    /** This install's settings as a file to save (#510) */
    exportSettings: () =>
      api
        .get<Blob>('/api/v1/admin/club/settings/export', { responseType: 'blob' })
        .then(r => ({ blob: r.data, filename: filenameFrom(r.headers['content-disposition']) ?? 'rctiming-club-settings.json' })),
    /** Previews (apply false) or imports a settings file read from disk; the answer lists its sections */
    importSettings: (file: unknown, apply: boolean) =>
      api.post<SettingsSectionDto[]>('/api/v1/admin/club/settings/import', file, { params: { apply } }).then(r => r.data),
    /** Switches HTTPS on or off for the next start by writing the settings file */
    changeTlsSetting: (enabled: boolean, port?: number) =>
      api.put<TlsStatusDto>('/api/v1/admin/tls/setting', { enabled, port }).then(r => r.data),
    uploadLogo: (file: File) => {
      const fd = new FormData();
      fd.append('file', file);
      return api.put<{ logoUrl: string }>('/api/v1/admin/club/logo', fd, {
        headers: { 'Content-Type': 'multipart/form-data' },
      }).then(r => r.data);
    },
  },

  // Split-loop decoders (#672)
  splitDecoders: {
    list: () =>
      api.get<SplitDecoderDto[]>('/api/v1/admin/split-decoders').then(r => r.data),
    create: (body: SplitDecoderInput) =>
      api.post<SplitDecoderDto>('/api/v1/admin/split-decoders', body).then(r => r.data),
    update: (id: number, body: SplitDecoderInput) =>
      api.put<SplitDecoderDto>(`/api/v1/admin/split-decoders/${id}`, body).then(r => r.data),
    delete: (id: number) =>
      api.delete(`/api/v1/admin/split-decoders/${id}`).then(() => undefined),
  },

  // Tracks (full CRUD)
  tracks: {
    list: () =>
      api.get<TrackDto[]>('/api/v1/admin/tracks').then(r => r.data),
    get: (id: number) =>
      api.get<TrackDto>(`/api/v1/admin/tracks/${id}`).then(r => r.data),
    create: (body: TrackInput) =>
      api.post<TrackDto>('/api/v1/admin/tracks', body).then(r => r.data),
    update: (id: number, body: TrackInput) =>
      api.put<TrackDto>(`/api/v1/admin/tracks/${id}`, body).then(r => r.data),
    /**
     * Sets the track's default lap limits (the ones for every class without its own), or takes them away when
     * no shortest lap is given. {@code existingId} is the default's id if the track already has one.
     */
    saveDefaultLimits: async (trackId: number, limits: DefaultLapLimits, existingId: number | undefined) => {
      if (limits.minLapSeconds === null) {
        if (existingId !== undefined) {
          await api.delete(`/api/v1/admin/tracks/thresholds/${existingId}`);
        }
        return;
      }
      await api.post(`/api/v1/admin/tracks/${trackId}/thresholds`, {
        racingClassId: null,
        minLapMs: Math.round(limits.minLapSeconds * 1000),
        maxLastLapMs: limits.maxLastLapSeconds === null ? null : Math.round(limits.maxLastLapSeconds * 1000),
      });
    },
    delete: (id: number) =>
      api.delete(`/api/v1/admin/tracks/${id}`),
  },

  // Format templates (full CRUD)
  formats: {
    /** One default config for each format type: what a new format of that type starts with. */
    defaults: () =>
      api.get<RaceFormatConfig[]>('/api/v1/admin/formats/defaults').then(r => r.data),
    list: () =>
      api.get<RaceFormatTemplateDto[]>('/api/v1/admin/formats').then(r => r.data),
    get: (id: number) =>
      api.get<RaceFormatTemplateDto>(`/api/v1/admin/formats/${id}`).then(r => r.data),
    create: (body: { name: string; config: RaceFormatConfig }) =>
      api.post<RaceFormatTemplateDto>('/api/v1/admin/formats', body).then(r => r.data),
    usage: (id: number) =>
      api.get<FormatUsageDto>(`/api/v1/admin/formats/${id}/usage`).then(r => r.data),
    update: (id: number, body: { name: string; config: RaceFormatConfig }) =>
      api.put<RaceFormatTemplateDto>(`/api/v1/admin/formats/${id}`, body).then(r => r.data),
    delete: (id: number) =>
      api.delete(`/api/v1/admin/formats/${id}`),
  },

  // Scoring systems
  scoringSystems: {
    list: (kind?: 'RACE' | 'CHAMPIONSHIP') =>
      api.get<ScoringSystemDto[]>('/api/v1/admin/scoring-systems', { params: kind ? { kind } : undefined }).then(r => r.data),
    create: (body: { name: string; config: ScoringConfig }) =>
      api.post<ScoringSystemDto>('/api/v1/admin/scoring-systems', body).then(r => r.data),
    update: (id: number, body: { name: string; config: ScoringConfig }) =>
      api.put<ScoringSystemDto>(`/api/v1/admin/scoring-systems/${id}`, body).then(r => r.data),
    clone: (id: number, name: string) =>
      api.post<ScoringSystemDto>(`/api/v1/admin/scoring-systems/${id}/clone`, { name }).then(r => r.data),
    delete: (id: number) =>
      api.delete(`/api/v1/admin/scoring-systems/${id}`),
    /** The system's rules as JSON text, for saving to a file. */
    exportText: (id: number) =>
      api.get<string>(`/api/v1/admin/scoring-systems/${id}/export`, { transformResponse: r => r as string }).then(r => r.data),
    /** Creates a system from the text of a JSON or YAML file. */
    importText: (name: string, text: string, yaml: boolean) =>
      api.post<ScoringSystemDto>('/api/v1/admin/scoring-systems/import', text, {
        params: { name },
        headers: { 'Content-Type': yaml ? 'application/yaml' : 'application/json' },
        transformRequest: [(data: string) => data],
      }).then(r => r.data),
  },

  // Competitors, also used for the driver search in championship exclusions
  competitors: {
    list: () =>
      api.get<CompetitorSummaryDto[]>('/api/v1/admin/competitors').then(r => r.data),
    /** The transponders from the driver's latest entry, to prefill a new one. */
    lastTransponders: (id: number) =>
      api.get<CompetitorTransponders>(`/api/v1/admin/competitors/${id}/last-transponders`).then(r => r.data),
    /** Every transponder number the driver has been linked to, newest first (#1177). */
    transponders: (id: number) =>
      api.get<KnownTransponderDto[]>(`/api/v1/admin/competitors/${id}/transponders`).then(r => r.data),
    /** Adds a number to the driver's list by hand; answers with the list. */
    addTransponder: (id: number, transponderNumber: string, label?: string) =>
      api.post<KnownTransponderDto[]>(`/api/v1/admin/competitors/${id}/transponders`, { transponderNumber, label })
        .then(r => r.data),
    /** Marks a number in use or no longer in use, or sets its label; answers with the list. */
    updateTransponder: (id: number, number: string, body: { active?: boolean; label?: string }) =>
      api.put<KnownTransponderDto[]>(
        `/api/v1/admin/competitors/${id}/transponders/${encodeURIComponent(number)}`, body).then(r => r.data),
    /** Set, change or clear (empty text) how a name is said aloud (#119). */
    setSpokenName: (id: number, spokenName: string) =>
      api.put<CompetitorSummaryDto>(`/api/v1/admin/competitors/${id}/spoken-name`, { spokenName })
        .then(r => r.data),
    /** Who changed how a competitor's name is said, newest first. Admin only. */
    changes: (id: number) =>
      api.get<CompetitorChangeDto[]>(`/api/v1/admin/competitors/${id}/changes`).then(r => r.data),
    /** Sets how the name is shown on public screens and in the live feed (#265). */
    setNameVisibility: (id: number, nameVisibility: NameVisibility) =>
      api.put<CompetitorSummaryDto>(`/api/v1/admin/competitors/${id}/name-visibility`, { nameVisibility })
        .then(r => r.data),
    /** Sets the category tags the driver holds; an empty list clears them (#494). */
    setCategories: (id: number, categories: string[]) =>
      api.put<CompetitorSummaryDto>(`/api/v1/admin/competitors/${id}/categories`, { categories })
        .then(r => r.data),
    possibleDuplicates: () =>
      api.get<CompetitorDuplicateGroupDto[]>('/api/v1/admin/competitors/possible-duplicates').then(r => r.data),
    mergePreview: (keepId: number, duplicateId: number) =>
      api.get<CompetitorMergePreview>('/api/v1/admin/competitors/merge-preview', { params: { keepId, duplicateId } })
        .then(r => r.data),
    /** Moves the duplicate's entries onto the competitor to keep and deletes the duplicate. */
    merge: (keepId: number, duplicateId: number) =>
      api.post<CompetitorMergeResult>('/api/v1/admin/competitors/merge', { keepId, duplicateId }).then(r => r.data),
    /** Everything held about one competitor, as a JSON file to save. Admin only; audited (#263). */
    exportPersonalData: (id: number) =>
      api.get<Blob>(`/api/v1/admin/competitors/${id}/personal-data`, { responseType: 'blob' })
        .then(r => ({ blob: r.data, filename: `competitor-${id}.json` })),
    /** Removes the name and identifiers, keeping results and standings. Cannot be undone (#263). */
    anonymise: (id: number) =>
      api.post<CompetitorAnonymiseResult>(`/api/v1/admin/competitors/${id}/anonymise`).then(r => r.data),
    /** The text spoken in the club's Piper voice, as audio. Rejects with a 503 when Piper is down. */
    previewSpeech: (text: string) =>
      api.post<Blob>('/api/v1/admin/competitors/spoken-name/preview', { text }, { responseType: 'blob' })
        .then(r => r.data),
  },

  audit: {
    search: (filter: AuditFilterParams, page: number, size: number) =>
      api.get<AuditPageDto>('/api/v1/admin/audit', { params: { ...filter, page, size } }).then(r => r.data),
  },
  retention: {
    policy: () => api.get<RetentionPolicyDto>('/api/v1/admin/retention').then(r => r.data),
  },
  // Day templates (#871)
  dayTemplates: {
    list: () => api.get<DayTemplateDto[]>('/api/v1/admin/day-templates').then(r => r.data),
    save: (body: { eventId: number; name: string; description?: string; replaceExisting?: boolean }) =>
      api.post<DayTemplateDto>('/api/v1/admin/day-templates', body).then(r => r.data),
    update: (id: number, body: { name: string; description?: string }) =>
      api.put<DayTemplateDto>(`/api/v1/admin/day-templates/${id}`, body).then(r => r.data),
    delete: (id: number) => api.delete(`/api/v1/admin/day-templates/${id}`),
    apply: (id: number, eventId: number, onlyIfEmpty = false) =>
      api.post<AppliedDayTemplateDto>(`/api/v1/admin/day-templates/${id}/apply`, { eventId, onlyIfEmpty }).then(r => r.data),
    /** Puts classes no plan group holds (such as ones an import added) into the plan groups the template gives them. */
    placeClasses: (id: number, eventId: number) =>
      api.post<{ placed: number; unplaced: number }>(`/api/v1/admin/day-templates/${id}/place-classes`, { eventId }).then(r => r.data),
  },

  // Experimental feature switches (#886)
  dayPlan: {
    /** What a new span of each type starts with. */
    defaults: () =>
      api.get<DayPlanDefaultsDto>('/api/v1/admin/day-plan-defaults').then(r => r.data),
    get: (eventId: number) =>
      api.get<DayPlanDto>(`/api/v1/admin/events/${eventId}/day-plan`).then(r => r.data),
    save: (eventId: number, days: DayPlanDayDto[], classFormats: Record<number, RaceFormatConfig>) =>
      api.put<DayPlanDto>(`/api/v1/admin/events/${eventId}/day-plan`, { days, classFormats }).then(r => r.data),
    /** Suggests each span's length for the plan as it stands in the planner, saved or not; saves nothing. */
    estimate: (eventId: number, days: DayPlanDayDto[], classFormats: Record<number, RaceFormatConfig>) =>
      api.post<DayPlanEstimateDto>(`/api/v1/admin/events/${eventId}/day-plan/estimate`, { days, classFormats }).then(r => r.data),
    /**
     * Makes the heats and empty finals from the saved plan; `replace` throws away a run order that has not started.
     * Without `maxCarsPerHeat` each class uses the most cars per heat set on its format.
     */
    generate: (eventId: number, maxCarsPerHeat: number | null, replace: boolean, heatLineups: HeatLineupDto[] = []) =>
      api.post<{ races: number }>(
        `/api/v1/admin/events/${eventId}/day-plan/${replace ? 'regenerate' : 'generate'}`, { maxCarsPerHeat, heatLineups },
      ).then(r => r.data),
    /** Shows what generating would make for the saved plan, without making it; nothing is stored. */
    generatePreview: (eventId: number, maxCarsPerHeat: number | null) =>
      api.post<GeneratePreviewDto>(
        `/api/v1/admin/events/${eventId}/day-plan/generate-preview`, { maxCarsPerHeat },
      ).then(r => r.data),
    /** Re-deals the uncalled qualifying heats by the event's practice ranking, once practice has finished. */
    seedFromPractice: (eventId: number) =>
      api.post<{ drivers: number; withoutTime: number }>(`/api/v1/admin/events/${eventId}/day-plan/seed-from-practice`).then(r => r.data),
  },
  experimental: {
    get: () => api.get<ExperimentalSettingsDto>('/api/v1/admin/experimental').then(r => r.data),
    save: (enabled: Record<string, boolean>) =>
      api.put<ExperimentalSettingsDto>('/api/v1/admin/experimental', { enabled }).then(r => r.data),
  },
  // Database backups (#22)
  backups: {
    list: () =>
      api.get<BackupsDto>('/api/v1/admin/backups').then(r => r.data),
    create: () =>
      api.post<BackupFileDto>('/api/v1/admin/backups').then(r => r.data),
    /** One backup file, to keep a copy off the laptop */
    download: (name: string) =>
      api
        .get<Blob>(`/api/v1/admin/backups/${encodeURIComponent(name)}/download`, { responseType: 'blob' })
        .then(r => ({ blob: r.data, filename: filenameFrom(r.headers['content-disposition']) ?? name })),
  },

  // API tokens for outside tools (#750)
  apiTokens: {
    list: () => api.get<ApiTokenDto[]>('/api/v1/admin/api-tokens').then(r => r.data),
    create: (body: CreateApiTokenRequest) =>
      api.post<CreatedApiTokenDto>('/api/v1/admin/api-tokens', body).then(r => r.data),
    revoke: (id: number) => api.delete(`/api/v1/admin/api-tokens/${id}`).then(() => undefined),
  },

  // Officials (#61)
  officials: {
    list: () =>
      api.get<OfficialDto[]>('/api/v1/admin/officials').then(r => r.data),
    /** Newest first, one page at a time; `before` is the id of the oldest change already shown. */
    changes: (before?: number) =>
      api.get<OfficialChangeDto[]>('/api/v1/admin/officials/changes',
        { params: { before, size: OFFICIAL_CHANGES_PAGE_SIZE } })
        .then(r => r.data),
    add: (body: AddOfficialRequest) =>
      api.post<OfficialDto>('/api/v1/admin/officials', body).then(r => r.data),
    changeRoles: (id: number, roles: OfficialRole[]) =>
      api.put<OfficialDto>(`/api/v1/admin/officials/${id}/roles`, { roles }).then(r => r.data),
    setPassword: (id: number, password: string) =>
      api.put(`/api/v1/admin/officials/${id}/password`, { password }).then(() => undefined),
    disable: (id: number) =>
      api.post<OfficialDto>(`/api/v1/admin/officials/${id}/disable`).then(r => r.data),
    enable: (id: number) =>
      api.post<OfficialDto>(`/api/v1/admin/officials/${id}/enable`).then(r => r.data),
  },

  // The event an Entry Export file belongs to, created from the file when there is none yet
  raceHubMeeting: {
    findOrCreate: (exportDocument: unknown) =>
      api
        .post<{ eventId: number; name: string; created: boolean }>('/api/v1/admin/racehub/meeting', exportDocument)
        .then(r => r.data),
  },

  // RaceHub's address, set once for results, the event picker, the class and format lists and imports
  raceHubAddress: {
    /** Blank clears it, so the settings file's address applies; an old full address is cut back to its host */
    set: (address: string) =>
      api.put<RaceHubAddressDto>('/api/v1/admin/racehub/address', { address }).then(r => r.data),
  },

  // Checks the address and key against RaceHub (changes nothing there)
  raceHubConnection: {
    test: () => api.post<RaceHubConnectionTestDto>('/api/v1/admin/racehub/test').then(r => r.data),
  },

  // Events RaceHub has released for timing
  raceHubEvents: {
    list: (query: RaceHubEventsQuery = { state: 'ready' }) =>
      api
        .get<RaceHubEventsDto>('/api/v1/admin/racehub/events', {
          params: { state: query.state, from: query.from || undefined, to: query.to || undefined },
        })
        .then(r => r.data),
    /** Creates the RCTC event if needed and points its entry feed at RaceHub; answers the RCTC event */
    take: (raceHubEventId: string, state: RaceHubEventsView = 'ready') =>
      api
        .post<{ id: number }>(`/api/v1/admin/racehub/events/${encodeURIComponent(raceHubEventId)}/take`, undefined, {
          params: { state },
        })
        .then(r => r.data),
  },

  // The club's classes as RaceHub lists them, and the club-wide links to racing classes
  raceHubClasses: {
    /** Asks RaceHub now, so calling it again re-fetches */
    list: () => api.get<RaceHubClassesDto>('/api/v1/admin/racehub/classes').then(r => r.data),
    link: (requests: LinkRaceHubClassRequest[]) =>
      api.post<ResolvedRaceHubClassDto[]>('/api/v1/admin/racehub/class-links', requests).then(r => r.data),
  },

  // The club's race formats as RaceHub lists them, and the club-wide links to format templates
  raceHubFormats: {
    /** Asks RaceHub now, so calling it again re-fetches */
    list: () => api.get<RaceHubFormatsDto>('/api/v1/admin/racehub/formats').then(r => r.data),
    link: (request: LinkRaceHubFormatRequest) => api.put<void>('/api/v1/admin/racehub/format-links', request),
  },

  // Club-wide links from a RaceHub race format to a day template (#871); they ask RaceHub for nothing
  raceHubDayTemplateLinks: {
    /** RaceHub format id to day template id */
    list: () => api.get<Record<string, number>>('/api/v1/admin/racehub/day-template-links').then(r => r.data),
    link: (formatId: string, dayTemplateId: number | null) =>
      api.put<void>('/api/v1/admin/racehub/day-template-links', { formatId, dayTemplateId }),
  },

  // Results sent to RaceHub (#27)
  resultsExports: {
    list: () =>
      api.get<ResultsExportsDto>('/api/v1/admin/results-exports').then(r => r.data),
    retry: (id: number) =>
      api.post(`/api/v1/admin/results-exports/${id}/retry`).then(() => undefined),
    /** Saves a new RaceHub key, used straight away; it is never sent back */
    setKey: (key: string) =>
      api.put<ResultsExportsDto>('/api/v1/admin/results-exports/key', { key }).then(r => r.data),
    /** Forgets the key saved here, so the settings file's applies again */
    clearKey: () =>
      api.delete<ResultsExportsDto>('/api/v1/admin/results-exports/key').then(r => r.data),
    /** Null clears the choice, so the default applies */
    setTarget: (target: ResultsPublishTarget | null) =>
      api.put<ResultsExportsDto>('/api/v1/admin/results-exports/target', { target }).then(r => r.data),
    /** The results site (static pages) as it stands now, as a zip */
    downloadSite: () =>
      api
        .get<Blob>('/api/v1/admin/results-site.zip', { responseType: 'blob' })
        .then(r => ({ blob: r.data, filename: filenameFrom(r.headers['content-disposition']) ?? 'results-site.zip' })),
    /** Queues the event's results for RaceHub again; safe to repeat */
    reupload: (eventId: number) =>
      api
        .post<{ exportId: number; revision: number }>(`/api/v1/admin/events/${eventId}/results-export/reupload`)
        .then(r => r.data),
    /** The event's results as they stand now, as a Results Export v1 file */
    download: (eventId: number) =>
      api
        .get<Blob>(`/api/v1/admin/events/${eventId}/results-export`, { responseType: 'blob' })
        .then(r => ({ blob: r.data, filename: filenameFrom(r.headers['content-disposition']) ?? `results-event-${eventId}.json` })),
  },
};

function filenameFrom(contentDisposition: unknown): string | null {
  if (typeof contentDisposition !== 'string') return null;
  const match = /filename="?([^";]+)"?/.exec(contentDisposition);
  return match ? match[1] : null;
}
