import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import { OverlayClockPanel, type OverlayClockText } from './OverlayClockPanel';
import type { BoardRaceDto } from '@/lib/boardsApi';

const race = (status: BoardRaceDto['status']) => ({ raceId: 1, label: '2WD A1', status }) as BoardRaceDto;
const idle: OverlayClockText = { text: null, overrun: false, elapsedText: null, totalText: null };

function panel(props: Partial<Parameters<typeof OverlayClockPanel>[0]>) {
  return render(
    <OverlayClockPanel race={null} nextLabel={null} autoRun={null} clock={idle} panelClass="" mutedClass="" overrunColour={null} {...props} />,
  );
}

describe('OverlayClockPanel', () => {
  it('shows nothing with no race and nothing next', () => {
    panel({});
    expect(screen.queryByLabelText('Race clock')).toBeNull();
  });

  it('counts to the start of the next heat from the server clock', async () => {
    const now = Date.now();
    panel({
      nextLabel: '2WD A2',
      autoRun: { phase: 'WAITING', heldReason: null, startAt: new Date(now + 42_000).toISOString(), serverTime: new Date(now).toISOString() },
    });
    expect(await screen.findByText('2WD A2 · starts in')).toBeInTheDocument();
    expect(screen.getByText(/^0:4[0-2]$/)).toBeInTheDocument();
  });

  it('names the heat on the grid when there is no start time', () => {
    panel({ race: race('GRID') });
    expect(screen.getByText('On the grid')).toBeInTheDocument();
    expect(screen.getByText('2WD A1')).toBeInTheDocument();
  });

  it('counts to the next heat, not the one just finished', () => {
    panel({ race: race('FINISHED'), nextLabel: '2WD A2' });
    expect(screen.getByText('2WD A2')).toBeInTheDocument();
    expect(screen.queryByText('2WD A1')).toBeNull();
  });

  it('shows elapsed of total and the time left while running', () => {
    panel({ race: race('RUNNING'), clock: { text: '1:48', overrun: false, elapsedText: '3:12', totalText: '5:00' } });
    expect(screen.getByText('Elapsed 3:12 of 5:00')).toBeInTheDocument();
    expect(screen.getByText('Left 1:48')).toBeInTheDocument();
  });

  it('shows only the time so far in a race with no length', () => {
    panel({ race: race('RUNNING'), clock: { text: '3:12', overrun: false, elapsedText: '3:12', totalText: null } });
    expect(screen.getByText('Elapsed')).toBeInTheDocument();
    expect(screen.getByText('3:12')).toBeInTheDocument();
  });

  it('shows the time to finish once the time is up', () => {
    panel({ race: race('RUNNING'), clock: { text: '0:20', overrun: true, elapsedText: '5:10', totalText: '5:00' } });
    expect(screen.getByText('Time up · finish within')).toBeInTheDocument();
    expect(screen.getByText('0:20')).toBeInTheDocument();
  });
});
