import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { WalkInDrawer } from './WalkInDrawer';

vi.mock('../walk-in/WalkInPanel', () => ({ WalkInPanel: ({ eventId }: { eventId: number }) => <p>Walk-in flow for {eventId}</p> }));

describe('WalkInDrawer', () => {
  it('shows the walk-in flow for the event when open', () => {
    render(<WalkInDrawer eventId={7} open onOpenChange={() => {}} />);
    expect(screen.getByText('Walk-in flow for 7')).toBeInTheDocument();
  });

  it('renders nothing when the drawer is closed', () => {
    render(<WalkInDrawer eventId={7} open={false} onOpenChange={() => {}} />);
    expect(screen.queryByText('Walk-in flow for 7')).not.toBeInTheDocument();
  });
});
