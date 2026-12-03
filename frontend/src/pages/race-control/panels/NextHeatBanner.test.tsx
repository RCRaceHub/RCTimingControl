import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { NextHeatBanner } from './NextHeatBanner';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

const NEXT = {
  raceId: 2, eventClassId: 1, sequenceInEvent: 2, roundNumber: 1, roundType: 'PRACTICE', className: '13.5 Touring',
  heatNumber: 2, finalLetter: null, status: 'PENDING', sequenceInRound: 2, startedAt: null,
} as RunOrderItemDto;

describe('NextHeatBanner', () => {
  it('names the next heat and opens it with one click', () => {
    const onOpen = vi.fn();
    render(<NextHeatBanner next={NEXT} title="Practice 1 — 13.5 Touring — Heat 2" onOpen={onOpen} />);

    expect(screen.getByText(/Practice 1 — 13.5 Touring — Heat 2/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Open and call grid' }));

    expect(onOpen).toHaveBeenCalledTimes(1);
  });

  it('says so when no heat is waiting', () => {
    render(<NextHeatBanner next={null} title="" onOpen={vi.fn()} />);

    expect(screen.getByText('No more heats are waiting.')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('leaves the button out and says why when the next final cannot be called yet', () => {
    render(<NextHeatBanner next={NEXT} title="Final A" onOpen={vi.fn()} blocked />);

    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(screen.getByText(/Qualifying heats for this final are still to finish/)).toBeInTheDocument();
  });
});
