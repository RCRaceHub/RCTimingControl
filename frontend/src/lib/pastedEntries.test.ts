import { describe, expect, it } from 'vitest';
import { parsePastedEntries } from './pastedEntries';

describe('parsePastedEntries', () => {
  it('reads comma, tab and semicolon lists and skips blank lines', () => {
    const { entries, problems } = parsePastedEntries('Sam Speed, 123456\n\nRuth Chassis\t234567\r\nTom;345678\n');
    expect(entries).toEqual([
      { name: 'Sam Speed', transponder: '123456' },
      { name: 'Ruth Chassis', transponder: '234567' },
      { name: 'Tom', transponder: '345678' },
    ]);
    expect(problems).toEqual([]);
  });

  it('keeps commas inside a name by splitting at the last one', () => {
    expect(parsePastedEntries('Speed, Sam, 123456').entries).toEqual([{ name: 'Speed, Sam', transponder: '123456' }]);
  });

  it('reports a line with no number or no name', () => {
    const { entries, problems } = parsePastedEntries('Sam Speed\n, 123');
    expect(entries).toEqual([]);
    expect(problems.map(p => p.line)).toEqual(['Sam Speed', ', 123']);
  });

  it('reports a repeated name or transponder', () => {
    const { entries, problems } = parsePastedEntries('Sam, 1\nsam , 2\nRuth, 1\nTom, 3');
    expect(entries.map(e => e.name)).toEqual(['Sam', 'Tom']);
    expect(problems).toHaveLength(2);
  });

  it('reports a header row and extra columns', () => {
    const { entries, problems } = parsePastedEntries('Name\tTransponder\nSam\t123\tTouring');
    expect(entries).toEqual([]);
    expect(problems).toHaveLength(2);
  });
});
