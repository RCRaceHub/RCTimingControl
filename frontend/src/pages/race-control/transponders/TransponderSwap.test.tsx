import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import TransponderSwap from './TransponderSwap';

// Transponder swap tests (L11, #1177): a list of the entry's numbers, each changed, removed or added by its place.

vi.mock('@/lib/raceControlApi', () => ({
  searchEntries: vi.fn(),
  swapTransponderAt: vi.fn(),
}));

import { searchEntries, swapTransponderAt } from '@/lib/raceControlApi';

const EVENT_ID = 7;

const sampleEntry = {
  entryId: 5,
  competitorName: 'Jane Doe',
  competitorId: 5,
  spokenName: null,
  speechName: 'Jane Doe', nameVisibility: 'SHOW' as const,
  className: 'Touring Stock',
  transponderNumber: '1234567',
  secondaryTransponderNumber: '2222',
  importedTransponderNumber: null,
  importedSecondaryTransponderNumber: null,
  transponders: ['1234567', '2222', '3333', '4444', '5555'],
};

beforeEach(() => {
  vi.mocked(searchEntries).mockReset();
  vi.mocked(swapTransponderAt).mockReset();
});

function renderSwap() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <TransponderSwap eventId={EVENT_ID} />
    </QueryClientProvider>,
  );
}

async function selectSampleEntry() {
  vi.mocked(searchEntries).mockResolvedValue([sampleEntry]);
  fireEvent.change(screen.getByPlaceholderText('Competitor name…'), { target: { value: 'doe' } });
  fireEvent.click(await screen.findByRole('button', { name: /jane doe/i }));
}

function change(position: number, number: string) {
  fireEvent.click(screen.getByRole('button', { name: `Change number ${position}` }));
  fireEvent.change(screen.getByLabelText(`New number for place ${position}`), { target: { value: number } });
  fireEvent.click(screen.getByRole('button', { name: 'Save' }));
}

describe('TransponderSwap', () => {
  it('lists every number, including a fifth', async () => {
    renderSwap();
    await selectSampleEntry();

    expect(screen.getAllByRole('listitem')).toHaveLength(5);
    expect(screen.getByText('#5555')).toBeInTheDocument();
  });

  it('shows the old and new numbers after changing the primary', async () => {
    vi.mocked(swapTransponderAt).mockResolvedValue({
      entryId: 5,
      slot: 'PRIMARY',
      oldTransponderNumber: '1234567',
      newTransponderNumber: '7654321',
    });

    renderSwap();
    await selectSampleEntry();
    change(1, '7654321');

    await screen.findByText(/swapped #1234567 → #7654321/i);
    expect(swapTransponderAt).toHaveBeenCalledWith(EVENT_ID, 5, 1, '7654321', '1234567');
    expect(screen.getByText('#7654321')).toBeInTheDocument();
  });

  it('changes a fifth number by its place', async () => {
    vi.mocked(swapTransponderAt).mockResolvedValue({
      entryId: 5,
      slot: 'ADDITIONAL',
      oldTransponderNumber: '5555',
      newTransponderNumber: '6666',
    });

    renderSwap();
    await selectSampleEntry();
    change(5, '6666');

    await screen.findByText(/swapped #5555 → #6666/i);
    expect(swapTransponderAt).toHaveBeenCalledWith(EVENT_ID, 5, 5, '6666', '5555');
  });

  it('removes a number with Remove, and the list closes up', async () => {
    vi.mocked(swapTransponderAt).mockResolvedValue({
      entryId: 5,
      slot: 'SECONDARY',
      oldTransponderNumber: '2222',
      newTransponderNumber: null,
    });

    renderSwap();
    await selectSampleEntry();
    fireEvent.click(screen.getByRole('button', { name: 'Remove number 2' }));

    await screen.findByText(/Removed transponder #2222/i);
    expect(swapTransponderAt).toHaveBeenCalledWith(EVENT_ID, 5, 2, '', '2222');
    expect(screen.getAllByRole('listitem')).toHaveLength(4);
  });

  it('adds a number after the others', async () => {
    vi.mocked(swapTransponderAt).mockResolvedValue({
      entryId: 5,
      slot: 'ADDITIONAL',
      oldTransponderNumber: null,
      newTransponderNumber: '7777',
    });

    renderSwap();
    await selectSampleEntry();
    fireEvent.change(screen.getByLabelText('New transponder number'), { target: { value: '7777' } });
    fireEvent.click(screen.getByRole('button', { name: '+ Add' }));

    await screen.findByText(/Added transponder #7777/i);
    expect(swapTransponderAt).toHaveBeenCalledWith(EVENT_ID, 5, 6, '7777', undefined);
    expect(screen.getAllByRole('listitem')).toHaveLength(6);
  });

  it('has no Remove for the primary and explains a blank primary instead of sending it', async () => {
    renderSwap();
    await selectSampleEntry();

    expect(screen.queryByRole('button', { name: 'Remove number 1' })).toBeNull();
    change(1, '');

    await screen.findByText(/can be replaced but not removed/i);
    expect(swapTransponderAt).not.toHaveBeenCalled();
  });

  it('says the number is used by another competitor on a 409, distinct from a 404', async () => {
    vi.mocked(swapTransponderAt).mockRejectedValue({
      response: { status: 409, data: { error: 'transponder_already_assigned' } },
    });

    renderSwap();
    await selectSampleEntry();
    change(1, '7654321');

    await screen.findByText(/already used by another competitor/i);
    expect(screen.queryByText('Entry not found.')).toBeNull();
  });

  it('says the race is under way when the swap is refused for that', async () => {
    vi.mocked(swapTransponderAt).mockRejectedValue({
      response: { status: 409, data: { error: 'race_under_way' } },
    });

    renderSwap();
    await selectSampleEntry();
    change(1, '7654321');

    await screen.findByText(/never changed during a race/i);
  });

  it('shows "Entry not found." on a 404, distinct from the 409 message', async () => {
    vi.mocked(swapTransponderAt).mockRejectedValue({
      response: { status: 404, data: { error: 'entry_not_found' } },
    });

    renderSwap();
    await selectSampleEntry();
    change(1, '7654321');

    await screen.findByText('Entry not found.');
    expect(screen.queryByText(/already used by another competitor/i)).toBeNull();
  });
});
