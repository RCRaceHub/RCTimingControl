import { describe, expect, it } from 'vitest';
import { everyoneOffLapZero, isClose, lapProgress, paceState, placesGained, predictedLaps, signalLost, signalLostIds } from './lapProgress';
import type { LiveTimingRowDto } from './raceControlApi';

type Derived = NonNullable<LiveTimingRowDto['derived']>;

const derived = (over: Partial<Derived> = {}): Derived => ({
  pace: 'on', lapState: 'under', lapElapsedMs: 4_000, signalLost: false, predictedLaps: 8, placesGained: 2,
  close: false, closeGapMs: 800, windowEndsMs: null, ...over,
});

const row = (over: Partial<LiveTimingRowDto> = {}): LiveTimingRowDto => ({
  entryId: 1, driverName: 'A', carNumber: '1', position: 2, lapsCompleted: 5, lastPassingTimeMs: 100_000,
  lastLapMs: 10_000, bestLapMs: 9_500, avgLapMs: 10_000, overallFastestLapMs: 9_000, lapsDown: 0,
  intervalLapsDown: 0, gapToLeaderMs: 3_000, gapToAheadMs: 800, totalTimeMs: 50_000, derived: derived(), ...over,
});

// The rules themselves are the server's (LiveTimingDerived); these tests cover how the browser reads them (#966)
describe('lapProgress', () => {
  it('shows the lap the server measured, moving on with this device\'s own timer', () => {
    const r = row();
    expect(lapProgress(r, 1_000_000)).toEqual({ fraction: 0.4, state: 'under' });
    // 3 s later on this device, without a new message
    expect(lapProgress(r, 1_003_000)).toEqual({ fraction: 0.7, state: 'under' });
  });

  it('keeps the bar full once the lap is past the average, and takes its colour from the server', () => {
    const r = row({ derived: derived({ lapState: 'late', lapElapsedMs: 12_000 }) });
    expect(lapProgress(r, 1_000_000)).toEqual({ fraction: 1, state: 'late' });
  });

  it('starts counting again from each new message', () => {
    lapProgress(row(), 1_000_000);
    expect(lapProgress(row({ derived: derived({ lapElapsedMs: 1_000 }) }), 1_050_000)?.fraction).toBe(0.1);
  });

  it('has nothing to show when the server sent no lap', () => {
    expect(lapProgress(row({ derived: derived({ lapState: null, lapElapsedMs: null }) }), 1_000_000)).toBeNull();
    expect(lapProgress(row({ derived: null }), 1_000_000)).toBeNull();
    expect(lapProgress(row({ derived: undefined }), 1_000_000)).toBeNull();
  });
});

describe('derived values', () => {
  it('reads pace, signal, predicted laps and places gained from the row', () => {
    expect(paceState(row())).toBe('on');
    expect(paceState(row({ derived: derived({ pace: 'off' }) }))).toBe('off');
    expect(paceState(row({ derived: null }))).toBeNull();
    expect(signalLost(row({ derived: derived({ signalLost: true }) }))).toBe(true);
    expect(signalLost(row())).toBe(false);
    expect(predictedLaps(row())).toBe(8);
    expect(predictedLaps(row({ derived: null }))).toBeNull();
    expect(placesGained(row())).toBe(2);
    expect(placesGained(row({ derived: derived({ placesGained: null }) }))).toBeNull();
  });

  it('lists the cars that have lost signal by entry id', () => {
    const rows = [row({ entryId: 1 }), row({ entryId: 2, derived: derived({ signalLost: true }) })];
    expect([...signalLostIds(rows)]).toEqual([2]);
  });
});

describe('isClose', () => {
  it('compares the server\'s close gap with the board\'s own threshold', () => {
    expect(isClose(row({ derived: derived({ closeGapMs: 800 }) }), 1000)).toBe(true);
    expect(isClose(row({ derived: derived({ closeGapMs: 1000 }) }), 1000)).toBe(true);
    expect(isClose(row({ derived: derived({ closeGapMs: 1001 }) }), 1000)).toBe(false);
  });

  it('is never close without a gap the server allows, or with the flag switched off', () => {
    expect(isClose(row({ derived: derived({ closeGapMs: null }) }), 1000)).toBe(false);
    expect(isClose(row({ derived: null }), 1000)).toBe(false);
    expect(isClose(row(), 0)).toBe(false);
  });
});

describe('everyoneOffLapZero', () => {
  it('is true only once every car has had a lap counted', () => {
    expect(everyoneOffLapZero([{ lapsCompleted: 1 }, { lapsCompleted: 2 }])).toBe(true);
    expect(everyoneOffLapZero([{ lapsCompleted: 0 }, { lapsCompleted: 1 }])).toBe(false);
  });
});
