import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { LinkedTransponderPanel } from './LinkedTransponderPanel';

const mockGetLinked = vi.fn();
const mockRelink = vi.fn();
vi.mock('@/lib/raceControlApi', () => ({
  getLinkedTransponders: (...args: unknown[]) => mockGetLinked(...args),
  relinkTransponder: (...args: unknown[]) => mockRelink(...args),
  swapTransponderDrivers: vi.fn(),
  getRaceEntries: vi.fn().mockResolvedValue([]),
}));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

function renderPanel() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <LinkedTransponderPanel raceId={7} />
    </QueryClientProvider>,
  );
}

describe('LinkedTransponderPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockRelink.mockResolvedValue({ lapsMoved: 3 });
  });

  it('offers Swap even when no number has been linked', async () => {
    mockGetLinked.mockResolvedValue([]);
    renderPanel();
    await waitFor(() => expect(mockGetLinked).toHaveBeenCalled());
    expect(screen.getByRole('button', { name: /swap two drivers/i })).toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('lists a link and unlinks it after confirming', async () => {
    mockGetLinked.mockResolvedValue([
      { transponderNumber: '5595666', entryId: 4, driverName: 'Kevin MacGregor', carNumber: '6', laps: 3 },
    ]);
    renderPanel();

    expect(await screen.findByText('Kevin MacGregor')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Unlink' }));
    // The confirm dialog's own Unlink button is the last one
    fireEvent.click((await screen.findAllByRole('button', { name: 'Unlink' })).at(-1)!);

    await waitFor(() => expect(mockRelink).toHaveBeenCalledWith(7, '5595666', null));
  });
});
