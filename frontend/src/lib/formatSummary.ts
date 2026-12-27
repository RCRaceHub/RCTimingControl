import type { RaceFormatConfig } from '@/lib/adminApi';

/** A count of finals rounds or legs: absent, 0 and 1 all mean the race is run once. */
function times(count: number | undefined): number {
  return Math.max(1, count ?? 1);
}

/** How many of several results count, in words; 0 or absent means all of them. */
function counting(counted: number | undefined, of: number): string {
  if (!counted || counted >= of) return 'all count';
  return `best ${counted} ${counted === 1 ? 'counts' : 'count'}`;
}

/**
 * How a class will be raced, in plain words, for the screens an official checks before the run order is made: how
 * often the finals are run is the part that is easy to get wrong from a list of settings.

 *
 * @param legsEveryFinal the event runs every final in legs, not the A final only
 */
export function formatSummary(format: RaceFormatConfig, legsEveryFinal = false): string {
  const heatsOnly = (format as { heatsOnly?: boolean }).heatsOnly === true;
  switch (format.type) {
    case 'TIMED':
      return `Races of ${format.durationMinutes} minutes.`;
    case 'BUMP_UP': {
      const heats = `${format.qualifyingHeats} qualifying rounds.`;
      if (heatsOnly) return `${heats} Heats only, no finals.`;
      const rounds = times(format.finalsRounds);
      const legs = times(format.finalLegs);
      let finals = 'Every final runs once.';
      if (rounds > 1) finals = `Every final runs ${rounds} times, ${counting(format.finalsRoundsCounted, rounds)}.`;
      else if (legs > 1 && legsEveryFinal) {
        finals = `Every final runs ${legs} times in legs, ${counting(format.legsCounted, legs)}.`;
      } else if (legs > 1) {
        finals = `The A final runs ${legs} times, ${counting(format.legsCounted, legs)}; other finals run once.`;
      }
      return `${heats} ${finals} Grid of ${format.gridSize}, ${format.bumpSpots} bump up.`;
    }
    case 'POINTS_FINALS': {
      const heats = `${format.qualifyingHeats} qualifying rounds.`;
      if (heatsOnly) return `${heats} Heats only, no finals.`;
      const legs = times(format.finalLegs);
      const which = legsEveryFinal ? 'Every final' : 'The A final';
      const a = legs > 1 ? `${which} runs ${legs} times, ${counting(format.legsCounted, legs)}.` : 'Each final runs once.';
      return `${heats} ${format.finalsCount} finals or more. ${a}`;
    }
    case 'SHIKABANE':
      return format.mains > 0 ? `Heats, then ${format.mains} mains.` : 'Heats only, no mains.';
  }
}

const LABELS: Record<string, string> = {
  type: 'Format type',
  durationMinutes: 'Race length (min)',
  qualifyingHeats: 'Qualifying rounds',
  heatDurationMinutes: 'Heat length (min)',
  maxCarsPerHeat: 'Most cars in a heat',
  qualifyingGapSeconds: 'Gap between qualifying races (s)',
  finalsGapSeconds: 'Gap between finals (s)',
  staggerIntervalSeconds: 'Stagger interval (s)',
  jumpStartRule: 'Jump start rule',
  startType: 'Start',
  qualifyingStartType: 'Qualifying start',
  finalsStartType: 'Finals start',
  qualifyingType: 'Qualifying type',
  consecutiveLaps: 'Consecutive laps',
  racePaddingMinutes: 'Time between races (min)',
  bestHeatsCount: 'Best heats counted',
  gridSize: 'Grid size',
  bumpSpots: 'Bump-up spots',
  finalsRounds: 'Rounds of finals',
  finalsRoundsCounted: 'Finals rounds counted',
  finalLegs: 'A final legs',
  legsCounted: 'A final legs counted',
  finalsCount: 'Number of finals',
  finalDurationMinutes: 'Final length (min)',
  maxRaceWindowSeconds: 'Longest race (s)',
  carsPerFinal: 'Cars per final',
  fillTopFirst: 'Fill finals from the top',
  scoringSystemId: 'Scoring system',
  splitTiedPlaces: 'Tied cars split',
  brcaQualifying: 'BRCA qualifying rules',
  winnerScoresZeroInQualifying: 'Qualifying winner scores zero',
  winnerScoresZeroInLegs: 'Leg winner scores zero',
  doubleWinnerSitsOut: 'Double winner sits out',
  lastLegBreaksTies: 'Last leg breaks ties',
  rotateHeats: 'Rotate heats',
  firstsTieBreak: 'Tie break on 1sts',
  heatsOnly: 'Heats only',
  heatLaps: 'Laps in a heat',
  mains: 'Number of mains',
  mainGridSize: 'Cars in a main',
  promotionSpots: 'Places moving up',
  zombieRound: 'Zombie round',
  falseStartPenaltyPoints: 'False start penalty points',
  zombieBonusPoints: 'Zombie bonus points',
};

/** Settings where 0 and 1 (and absent) are the same thing. */
const RUN_COUNTS = new Set(['finalsRounds', 'finalLegs']);

function show(key: string, value: unknown): string {
  if (RUN_COUNTS.has(key)) return String(times(value as number | undefined));
  if (key === 'scoringSystemId') return value == null ? 'none' : `system ${String(value)}`;
  if (value === true) return 'yes';
  if (value === false || value == null) return 'no';
  if (typeof value === 'string') return value.toLowerCase().replaceAll('_', ' ');
  return String(value);
}

/** One setting that is not the same in two formats, both sides written for people. */
export interface FormatDifference {
  label: string;
  from: string;
  to: string;
}

/** The settings that differ between two formats, in the order the second lists them. */
export function formatDifferences(from: RaceFormatConfig, to: RaceFormatConfig): FormatDifference[] {
  const a = from as unknown as Record<string, unknown>;
  const b = to as unknown as Record<string, unknown>;
  const keys = [...new Set([...Object.keys(b), ...Object.keys(a)])];
  return keys.flatMap(key => {
    const before = show(key, a[key]);
    const after = show(key, b[key]);
    return before === after ? [] : [{ label: LABELS[key] ?? key, from: before, to: after }];
  });
}
