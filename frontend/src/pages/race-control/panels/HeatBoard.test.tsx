import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { HeatBoard } from './HeatBoard';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

const mockEntries = vi.fn();
const mockApply = vi.fn();
const mockLock = vi.fn();
vi.mock('@/lib/raceControlApi', () => ({
  getRaceEntries: (...args: unknown[]) => mockEntries(...args),
  applyHeatLayout: (...args: unknown[]) => mockApply(...args),
  setHeatLock: (...args: unknown[]) => mockLock(...args),
}));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const heat = (raceId: number, heatNumber: number, extra: Partial<RunOrderItemDto> = {}): RunOrderItemDto => ({
  raceId, eventClassId: 7, sequenceInEvent: 1, roundNumber: 1, roundType: 'QUALIFIER', className: 'Buggy',
  heatNumber, finalLetter: null, status: 'PENDING', sequenceInRound: heatNumber, startedAt: null, ...extra,
});

function fakeTransfer() {
  const data: Record<string, string> = {};
  return {
    setData: (k: string, v: string) => { data[k] = v; },
    getData: (k: string) => data[k] ?? '',
    get types() { return Object.keys(data); },
    effectAllowed: 'none',
  };
}

describe('HeatBoard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockApply.mockResolvedValue(undefined);
    mockLock.mockResolvedValue(undefined);
    mockEntries.mockImplementation(async (raceId: number) => [
      { entryId: raceId * 10 + 1, racerName: `Driver ${raceId}a`, carNumber: '1', gridPosition: 1, locked: false,
        previousLabel: 'Q1', previousPosition: 2, previousBestLapMs: 14203 },
      { entryId: raceId * 10 + 2, racerName: `Driver ${raceId}b`, carNumber: '2', gridPosition: 2, locked: false,
        previousLabel: null, previousPosition: null, previousBestLapMs: null },
    ]);
  });

  function renderBoard(heats: RunOrderItemDto[], canMove = true) {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={client}>
        <HeatBoard heats={heats} canMove={canMove} allRounds />
      </QueryClientProvider>,
    );
  }

  it('shows a column per heat with each driver, their earlier result and no staged changes', async () => {
    renderBoard([heat(1, 1), heat(2, 2)]);
    expect(await screen.findByText('Driver 1a')).toBeInTheDocument();
    expect(screen.getAllByText('Q1: P2 · 14.203')).toHaveLength(2);
    expect(screen.getAllByText('No earlier result')).toHaveLength(2);
    expect(screen.getByText('No changes staged')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Apply changes' })).toBeDisabled();
  });

  it('stages a drag to another heat, then applies it in one request', async () => {
    renderBoard([heat(1, 1), heat(2, 2)]);
    const card = (await screen.findByText('Driver 1a')).closest('li')!;
    const transfer = fakeTransfer();
    fireEvent.dragStart(card, { dataTransfer: transfer });
    fireEvent.drop(screen.getByLabelText('Board heat 2'), { dataTransfer: transfer });

    expect(await screen.findByText('1 change staged')).toBeInTheDocument();
    expect(mockApply).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Apply changes' }));
    await waitFor(() => expect(mockApply).toHaveBeenCalledWith(
      [{ kind: 'MOVE_HEAT', raceId: 1, entryId: 11, targetRaceId: 2, allRounds: true }]));
  });

  it('undoes and discards a staged change', async () => {
    renderBoard([heat(1, 1), heat(2, 2)]);
    const card = (await screen.findByText('Driver 1a')).closest('li')!;
    const transfer = fakeTransfer();
    fireEvent.dragStart(card, { dataTransfer: transfer });
    fireEvent.drop(screen.getByLabelText('Board heat 2'), { dataTransfer: transfer });
    await screen.findByText('1 change staged');

    fireEvent.click(screen.getByRole('button', { name: /Undo/ }));
    expect(screen.getByText('No changes staged')).toBeInTheDocument();
  });

  it('locks a driver at once and refuses to move a locked driver', async () => {
    mockEntries.mockImplementation(async (raceId: number) => [
      { entryId: raceId * 10 + 1, racerName: `Driver ${raceId}a`, carNumber: '1', gridPosition: 1, locked: true,
        previousLabel: null, previousPosition: null, previousBestLapMs: null },
      { entryId: raceId * 10 + 2, racerName: `Driver ${raceId}b`, carNumber: '2', gridPosition: 2, locked: false,
        previousLabel: null, previousPosition: null, previousBestLapMs: null },
    ]);
    renderBoard([heat(1, 1), heat(2, 2)]);
    const card = (await screen.findByText('Driver 1a')).closest('li')!;
    expect(card).toHaveAttribute('draggable', 'false');

    fireEvent.click(screen.getByRole('button', { name: 'Lock Driver 1b' }));
    await waitFor(() => expect(mockLock.mock.calls[0]).toEqual([1, { entryId: 12, locked: true }]));
  });

  it('is read-only for a heat that has been called, and without permission to move', async () => {
    renderBoard([heat(1, 1), heat(2, 2, { status: 'GRID' })]);
    await screen.findByText('Driver 1a');
    expect(screen.queryByRole('button', { name: 'Lock heat 2' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Lock heat 1' })).toBeInTheDocument();
  });

  it('shows no controls when the official may not move drivers', async () => {
    renderBoard([heat(1, 1), heat(2, 2)], false);
    await screen.findByText('Driver 1a');
    expect(screen.queryByRole('button', { name: 'Apply changes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Lock/ })).not.toBeInTheDocument();
  });
});
