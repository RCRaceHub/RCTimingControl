import { describe, expect, it } from 'vitest';
import { matchesSearch } from './scrutineerSearch';
import type { ScrutineerDriver } from './scrutineeringApi';

const driver: ScrutineerDriver = {
  entryId: 1, name: 'Ann Smith', carNumber: '14', gridPosition: 1, transponders: ['2222222', '7777777'],
  cleared: false, failed: false, items: [],
};

describe('matchesSearch', () => {
  it('matches everyone when nothing is typed', () => {
    expect(matchesSearch(driver, '  ')).toBe(true);
  });

  it('matches part of a name, ignoring case', () => {
    expect(matchesSearch(driver, 'smi')).toBe(true);
    expect(matchesSearch(driver, 'jones')).toBe(false);
  });

  it('matches a car number exactly, not as a part of another number', () => {
    expect(matchesSearch(driver, '14')).toBe(true);
    expect(matchesSearch(driver, '4')).toBe(false);
  });

  it('matches either transponder number', () => {
    expect(matchesSearch(driver, '7777')).toBe(true);
  });
});
