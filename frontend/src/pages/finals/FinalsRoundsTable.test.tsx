import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { FinalsRoundsTable } from './FinalsRoundsTable';

const rounds = {
  eventClassId: 1, className: 'Buggy', rounds: 3, roundsCounted: 1, scoredRounds: [1, 3], complete: false,
  rows: [{
    position: 1, entryId: 10, competitorId: 5, driverName: 'Ann Racer', carNumber: '4', points: 1, laps: 20,
    timeMs: 300_000, legPoints: [1, 2], counted: [true, false],
  }],
};

describe('FinalsRoundsTable', () => {
  it('heads a column for each scored round and strikes through a dropped one', () => {
    render(<FinalsRoundsTable rounds={rounds} />);

    expect(screen.getByRole('columnheader', { name: 'Round 3' })).toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Round 2' })).not.toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '2' })).toHaveClass('line-through');
  });
});
