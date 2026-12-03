import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { WalkInDrawer } from './WalkInDrawer';
import { SwapTransponderDialog } from './SwapTransponderDialog';

vi.mock('../walk-in/WalkInPanel', () => ({ WalkInPanel: ({ eventId }: { eventId: number }) => <p>Walk-in flow for {eventId}</p> }));
vi.mock('../transponders/TransponderSwap', () => ({ default: ({ eventId }: { eventId: number }) => <p>Swap form for {eventId}</p> }));

describe('cockpit walk-in drawer and swap dialog', () => {
  it('shows the walk-in flow for the event when open', () => {
    render(<WalkInDrawer eventId={7} open onOpenChange={() => {}} />);
    expect(screen.getByText('Walk-in flow for 7')).toBeInTheDocument();
  });

  it('renders nothing when the drawer is closed', () => {
    render(<WalkInDrawer eventId={7} open={false} onOpenChange={() => {}} />);
    expect(screen.queryByText('Walk-in flow for 7')).not.toBeInTheDocument();
  });

  it('shows the swap form for the event when open', () => {
    render(<SwapTransponderDialog eventId={7} open onOpenChange={() => {}} />);
    expect(screen.getByText('Swap form for 7')).toBeInTheDocument();
  });
});
