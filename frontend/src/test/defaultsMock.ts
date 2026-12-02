import type { DayPlanDefaultsDto, RaceFormatConfig } from '@/lib/adminApi';

/** What `GET /admin/formats/defaults` answers, for tests that render a screen which starts a new format. */
export const FORMAT_DEFAULTS = [
  { type: 'TIMED', durationMinutes: 5, startType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'ROUND_BY_ROUND',
    racePaddingMinutes: 2, staggerIntervalSeconds: 5 },
  { type: 'POINTS_FINALS', qualifyingHeats: 3, finalsCount: 3, finalDurationMinutes: 5, heatDurationMinutes: 5,
    qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'ROUND_BY_ROUND', racePaddingMinutes: 2,
    staggerIntervalSeconds: 5, maxCarsPerHeat: 6, qualifyingGapSeconds: 120, finalsGapSeconds: 120 },
  { type: 'BUMP_UP', qualifyingHeats: 3, heatDurationMinutes: 5, bestHeatsCount: 2, gridSize: 10, bumpSpots: 3,
    qualifyingStartType: 'STAGGER', finalsStartType: 'GRID', qualifyingType: 'ROUND_BY_ROUND', racePaddingMinutes: 2,
    staggerIntervalSeconds: 5, finalsRounds: 1, finalsRoundsCounted: 0, finalLegs: 0, legsCounted: 0,
    maxCarsPerHeat: 6, qualifyingGapSeconds: 120, finalsGapSeconds: 120 },
  { type: 'SHIKABANE', heatDurationMinutes: 5, startType: 'GRID', finalsStartType: 'GRID', staggerIntervalSeconds: 5,
    falseStartPenaltyPoints: 3, zombieBonusPoints: 1, heatLaps: 0, mains: 0, mainGridSize: 8, promotionSpots: 1,
    zombieRound: false, maxCarsPerHeat: 6, qualifyingGapSeconds: 120, finalsGapSeconds: 120 },
] as unknown as RaceFormatConfig[];

export function defaultConfigFor(type: RaceFormatConfig['type']): RaceFormatConfig {
  return FORMAT_DEFAULTS.find(c => c.type === type)!;
}

export const DAY_PLAN_DEFAULTS: DayPlanDefaultsDto = {
  gapSeconds: 120,
  spans: [
    { type: 'FREE_PRACTICE', windowMinutes: 30 }, { type: 'SEEDED_PRACTICE', windowMinutes: 60 },
    { type: 'QUALIFYING', windowMinutes: 120 }, { type: 'FINALS', windowMinutes: 150 },
    { type: 'ONE_OFF', windowMinutes: 30 }, { type: 'BREAK', windowMinutes: 30 },
  ],
};

/** A stand-in for `@/hooks/admin/useAdminDefaults` that answers at once with the defaults above. */
export const defaultsHooksMock = {
  useFormatDefaults: () => ({ defaultConfigFor, ready: true }),
  useDayPlanDefaults: () => ({ data: DAY_PLAN_DEFAULTS }),
  useRoundDefaults: () => ({ data: undefined, isSuccess: false }),
};
