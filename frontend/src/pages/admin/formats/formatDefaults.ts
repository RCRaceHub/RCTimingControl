import type { RaceFormatConfig, TimedRaceConfig } from '@/lib/adminApi';

/** Settings a new timed race starts with, shared by the formats page and the day planner. */
export const TIMED_DEFAULTS: Omit<TimedRaceConfig, 'type'> = {
  durationMinutes: 5,
  startType: 'STAGGER',
  finalsStartType: 'GRID',
  qualifyingType: 'ROUND_BY_ROUND',
  racePaddingMinutes: 2,
  staggerIntervalSeconds: 5,
};

/** A fresh timed race config, for a screen that starts a group with no rules yet. */
export const defaultTimedConfig = (): RaceFormatConfig => ({ type: 'TIMED', ...TIMED_DEFAULTS });
