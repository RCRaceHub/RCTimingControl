import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';

import { RunOrderPanel } from './RunOrderPanel';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

function item(overrides: Partial<RunOrderItemDto>): RunOrderItemDto {
  return {
    raceId: 1,
    eventClassId: 1,
    sequenceInEvent: 1,
    roundNumber: 1,
    roundType: 'FINAL',
    className: 'Buggy',
    heatNumber: 1,
    finalLetter: 'B',
    status: 'PENDING',
    sequenceInRound: 1,
    startedAt: null,
    classColour: null,
    ...overrides,
  };
}

describe('RunOrderPanel', () => {
  it('offers to move pending finals when one runs in legs, and reports the move', () => {
    const onMoveFinal = vi.fn();
    render(
      <RunOrderPanel
        items={[
          item({ raceId: 1, finalLetter: 'B' }),
          item({ raceId: 2, finalLetter: 'A', heatNumber: 1 }),
          item({ raceId: 3, finalLetter: 'A', heatNumber: 2 }),
        ]}
        selectedRaceId={null}
        onSelect={() => {}}
        onMoveFinal={onMoveFinal}
      />,
    );

    const down = screen.getAllByRole('button', { name: /earlier|later/ });
    expect(down).toHaveLength(6);
    fireEvent.click(screen.getAllByRole('button', { name: /later/ })[0]);
    expect(onMoveFinal).toHaveBeenCalledWith(1, 'DOWN');
  });

  it('offers no moves when no final runs in legs', () => {
    render(
      <RunOrderPanel
        items={[item({ raceId: 1 }), item({ raceId: 2, finalLetter: 'A' })]}
        selectedRaceId={null}
        onSelect={() => {}}
        onMoveFinal={vi.fn()}
      />,
    );

    expect(screen.queryByRole('button', { name: /earlier|later/ })).not.toBeInTheDocument();
  });
});

describe('RunOrderPanel grouping (#770)', () => {
  it('groups heats under their round and marks the next race to run', () => {
    render(
      <RunOrderPanel
        items={[
          item({ raceId: 1, roundType: 'QUALIFIER', roundNumber: 1, finalLetter: null, status: 'FINISHED' }),
          item({ raceId: 2, roundType: 'QUALIFIER', roundNumber: 1, finalLetter: null, heatNumber: 2, next: true }),
          item({ raceId: 3, roundType: 'FINAL', finalLetter: 'A' }),
        ]}
        selectedRaceId={null}
        onSelect={() => {}}
      />,
    );

    expect(screen.getAllByRole('heading', { level: 4 }).map((h) => h.textContent)).toEqual(['Qualifier 1', 'Finals']);
    expect(screen.getAllByText('NEXT')).toHaveLength(1);
  });

  it('marks no race next while one is on track', () => {
    render(
      <RunOrderPanel
        items={[item({ raceId: 1, status: 'RUNNING', current: true }), item({ raceId: 2, heatNumber: 2 })]}
        selectedRaceId={null}
        onSelect={() => {}}
      />,
    );

    expect(screen.queryByText('NEXT')).not.toBeInTheDocument();
  });

  it('groups heats under the day plan span they belong to', () => {
    const items = [item({ raceId: 1 }), item({ raceId: 2, roundNumber: 2 }), item({ raceId: 3, roundType: 'FINAL', roundNumber: 1 })];
    const spanOfRace = new Map([
      [1, { id: 1, name: 'Qualifying', day: 1 }], [2, { id: 1, name: 'Qualifying', day: 1 }], [3, { id: 2, name: 'Finals', day: 1 }],
    ]);
    render(<RunOrderPanel items={items} selectedRaceId={null} onSelect={vi.fn()} spanOfRace={spanOfRace} />);

    expect(screen.getAllByTestId('run-order-span').map((h) => h.textContent)).toEqual(['Qualifying', 'Finals']);
    expect(screen.queryByTestId('run-order-day')).not.toBeInTheDocument();
  });

  it('marks where one plan day ends and the next begins', () => {
    const items = [item({ raceId: 1 }), item({ raceId: 2, roundType: 'FINAL', roundNumber: 1 })];
    const spanOfRace = new Map([[1, { id: 1, name: 'Qualifying', day: 1 }], [2, { id: 2, name: 'Finals', day: 2 }]]);
    render(<RunOrderPanel items={items} selectedRaceId={null} onSelect={vi.fn()} spanOfRace={spanOfRace} />);

    expect(screen.getByTestId('run-order-day')).toHaveTextContent('End of day 1 · Start of day 2');
    expect(screen.getAllByTestId('run-order-span').map((h) => h.textContent)).toEqual(['Qualifying', 'Finals']);
  });

  it('still marks the day change when a race with no span sits between the two days', () => {
    const items = [item({ raceId: 1 }), item({ raceId: 2, roundNumber: 2 }), item({ raceId: 3, roundType: 'FINAL', roundNumber: 1 })];
    const spanOfRace = new Map([[1, { id: 1, name: 'Qualifying', day: 1 }], [3, { id: 2, name: 'Finals', day: 2 }]]);
    render(<RunOrderPanel items={items} selectedRaceId={null} onSelect={vi.fn()} spanOfRace={spanOfRace} />);

    expect(screen.getByTestId('run-order-day')).toHaveTextContent('End of day 1 · Start of day 2');
  });
});
