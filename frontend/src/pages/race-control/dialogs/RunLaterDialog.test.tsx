import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { RunLaterDialog } from './RunLaterDialog';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

function item(raceId: number, heatNumber: number, status: RunOrderItemDto['status']): RunOrderItemDto {
  return {
    raceId, eventClassId: 1, sequenceInEvent: 1, roundNumber: 1, roundType: 'QUALIFIER', className: 'Buggy',
    heatNumber, finalLetter: null, status, sequenceInRound: heatNumber, startedAt: null, classColour: null, finalsRound: null,
  };
}

describe('RunLaterDialog', () => {
  const runOrder = [item(1, 1, 'PENDING'), item(2, 2, 'PENDING')];

  it('says there is nothing to run it after when the heat is last', () => {
    render(<RunLaterDialog race={runOrder[1]} runOrder={runOrder} restartFirst={false} open busy={false}
      onOpenChange={vi.fn()} onConfirm={vi.fn()} />);
    expect(screen.getByText('There is no later race to run it after.')).toBeInTheDocument();
  });

  it('keeps the button disabled until a race is picked and says the race restarts when it has started', () => {
    render(<RunLaterDialog race={runOrder[0]} runOrder={runOrder} restartFirst open busy={false}
      onOpenChange={vi.fn()} onConfirm={vi.fn()} />);
    expect(screen.getByRole('button', { name: 'Restart and run later' })).toBeDisabled();
    expect(screen.getByText(/restarted from scratch/)).toBeInTheDocument();
  });
});
