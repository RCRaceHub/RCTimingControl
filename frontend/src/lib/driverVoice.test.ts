import { describe, expect, it } from 'vitest';
import { DEFAULT_SETTINGS, composeCue, type DriverCue } from './driverVoice';

const cue: DriverCue = {
  type: 'driverCue', id: 'a', at: 1, entryId: 4, kind: 'lap',
  segments: [
    { kind: 'lap', text: '12 point 3', gapMs: null, closing: false },
    { kind: 'best', text: 'plus point 2', gapMs: null, closing: false },
    { kind: 'ahead', text: 'Priya, 1 point 4 ahead, closing', gapMs: 1400, closing: true },
    { kind: 'behind', text: 'Chris, 5 point 0 behind', gapMs: 5000, closing: false },
  ],
};

describe('composeCue', () => {
  it('joins the calls the driver wants and leaves out gaps over the limit', () => {
    expect(composeCue(cue, DEFAULT_SETTINGS)).toBe('12 point 3. Priya, 1 point 4 ahead, closing');
  });

  it('adds the plus time at full detail', () => {
    expect(composeCue(cue, { ...DEFAULT_SETTINGS, detail: 'full', gapUnderS: 10 })).toBe(
      '12 point 3. plus point 2. Priya, 1 point 4 ahead, closing. Chris, 5 point 0 behind',
    );
  });

  it('says only the lap time when set to lap times only', () => {
    expect(composeCue(cue, { ...DEFAULT_SETTINGS, detail: 'lapsOnly' })).toBe('12 point 3');
  });

  it('drops the closing words when the driver does not want them', () => {
    expect(composeCue(cue, { ...DEFAULT_SETTINGS, closing: false })).toBe('12 point 3. Priya, 1 point 4 ahead');
  });

  it('returns null when everything is switched off', () => {
    const off = { ...DEFAULT_SETTINGS, lap: false, best: false, ahead: false, behind: false };
    expect(composeCue(cue, off)).toBeNull();
  });

  it('keeps a penalty call off until the driver ticks it', () => {
    const penalty: DriverCue = {
      ...cue, kind: 'penalty',
      segments: [{ kind: 'penalty', text: 'Penalty, 5 seconds', gapMs: null, closing: false }],
    };
    expect(composeCue(penalty, DEFAULT_SETTINGS)).toBeNull();
    expect(composeCue(penalty, { ...DEFAULT_SETTINGS, penalty: true })).toBe('Penalty, 5 seconds');
  });
});
