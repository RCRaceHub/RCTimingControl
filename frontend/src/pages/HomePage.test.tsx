import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import HomePage from './HomePage';

const auth = vi.hoisted(() => ({ value: { user: null as unknown, isLoading: false } }));
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => auth.value }));
vi.mock('@/lib/raceControlApi', () => ({ getPublicExperiments: vi.fn() }));
vi.mock('@/lib/boardsApi', () => ({ getNowNext: vi.fn() }));

import { getPublicExperiments } from '@/lib/raceControlApi';
import { getNowNext } from '@/lib/boardsApi';

function renderHome() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/login" element={<div>login page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('HomePage', () => {
  beforeEach(() => {
    auth.value = { user: null, isLoading: false };
    vi.mocked(getNowNext).mockResolvedValue({
      eventId: 1, eventName: 'Meeting', currentRace: null, nextRace: null, lastCompletedRace: null,
    });
  });

  it('goes to sign in while the switch is off', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: [] });
    renderHome();

    expect(await screen.findByText('login page')).toBeInTheDocument();
  });

  it('goes to sign in when the switch cannot be read', async () => {
    vi.mocked(getPublicExperiments).mockRejectedValue(new Error('down'));
    renderHome();

    expect(await screen.findByText('login page')).toBeInTheDocument();
  });

  it('offers spectator and staff buttons while the switch is on', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['landingChooser'] });
    renderHome();

    expect(await screen.findByTestId('home-spectator')).toHaveAttribute('href', '/events');
    expect(screen.getByTestId('home-staff')).toHaveAttribute('href', '/login');
    expect(screen.queryByTestId('home-live')).not.toBeInTheDocument();
  });

  it('offers the driver voice page only while that experiment is on', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['landingChooser', 'driverVoice'] });
    renderHome();

    expect(await screen.findByTestId('home-driver-voice')).toHaveAttribute('href', '/listen');
  });

  it('leaves out the driver voice button while that experiment is off', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['landingChooser'] });
    renderHome();

    await screen.findByTestId('home-spectator');
    expect(screen.queryByTestId('home-driver-voice')).not.toBeInTheDocument();
  });

  it('links to the live race while one is running', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['landingChooser'] });
    vi.mocked(getNowNext).mockResolvedValue({
      eventId: 1, eventName: 'Meeting', nextRace: null, lastCompletedRace: null,
      currentRace: { raceId: 4, label: 'Heat 2' } as never,
    });
    renderHome();

    await waitFor(() => expect(screen.getByTestId('home-live')).toHaveTextContent('Live now: Heat 2'));
    expect(screen.getByTestId('home-live')).toHaveAttribute('href', '/boards/live-race');
  });

  it('sends a signed-in official to where they land today', async () => {
    auth.value = { user: { id: '1' }, isLoading: false };
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['landingChooser'] });
    renderHome();

    expect(await screen.findByText('login page')).toBeInTheDocument();
  });
});
