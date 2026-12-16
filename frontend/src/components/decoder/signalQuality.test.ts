import { describe, expect, it } from 'vitest';
import { merQuality } from './signalQuality';

describe('merQuality', () => {
  it('rates quality in OpenStint\'s bands', () => {
    expect(merQuality(2.9).label).toBe('Bad');
    expect(merQuality(5).label).toBe('Meh');
    expect(merQuality(8).label).toBe('Good');
    expect(merQuality(9.5).label).toBe('Golden');
  });
});
