import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { SwapTransponderDialog } from './SwapTransponderDialog';

vi.mock('../transponders/TransponderSwap', () => ({ default: ({ eventId }: { eventId: number }) => <p>Swap form for {eventId}</p> }));

describe('SwapTransponderDialog', () => {
  it('shows the swap form for the event when open', () => {
    render(<SwapTransponderDialog eventId={7} open onOpenChange={() => {}} />);
    expect(screen.getByText('Swap form for 7')).toBeInTheDocument();
  });
});
