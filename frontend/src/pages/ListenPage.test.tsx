import { describe, expect, it, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import ListenPage from './ListenPage';

vi.mock('@/lib/boardsApi', async importOriginal => ({
  ...(await importOriginal<object>()),
  getNowNext: vi.fn().mockResolvedValue({ eventId: 4, eventName: 'Club day', currentRace: null, nextRace: null, lastCompletedRace: null }),
  getDriverVoiceDrivers: vi.fn().mockResolvedValue([
    { competitorId: 1, name: 'Sam Taylor', entryIds: [10] },
    { competitorId: 2, name: 'Priya Shah', entryIds: [11, 12] },
  ]),
}));
vi.mock('@/lib/stompConnection', () => ({ subscribeTopic: vi.fn(() => () => {}) }));

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><ListenPage /></QueryClientProvider>);
}

describe('ListenPage', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('lets the driver pick their name and start listening', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: 'Priya Shah' }));
    fireEvent.click(screen.getByRole('button', { name: /Start listening as Priya Shah/ }));
    await waitFor(() => expect(screen.getByText('Waiting for your next lap.')).toBeInTheDocument());
    expect(localStorage.getItem('rctc.driverVoice.driver')).toBe('2');
  });
});
