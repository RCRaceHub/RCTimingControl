import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { PublicTabBar } from './PublicTabBar';
import { getPublicExperiments } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', () => ({ getPublicExperiments: vi.fn() }));

function renderAt(path: string) {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={[path]}><PublicTabBar /></MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('PublicTabBar', () => {
  beforeEach(() => vi.mocked(getPublicExperiments).mockReset());

  it('shows the tabs on a public page while its switch is on, marking the current one', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['phoneNav'] });
    renderAt('/results/12');
    expect(await screen.findByRole('link', { name: 'Results' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('link', { name: 'Schedule' })).toHaveAttribute('href', '/events');
    expect(screen.getByRole('link', { name: 'Live' })).toHaveAttribute('href', '/boards/live-race');
  });

  it('adds a Practice tab when the practice switch is on too', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['phoneNav', 'publicPractice'] });
    renderAt('/practice');
    expect(await screen.findByRole('link', { name: 'Practice' })).toHaveAttribute('aria-current', 'page');
  });

  it('has no Practice tab with only the phone bar on', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['phoneNav'] });
    renderAt('/events');
    await screen.findByRole('link', { name: 'Schedule' });
    expect(screen.queryByRole('link', { name: 'Practice' })).not.toBeInTheDocument();
  });

  it('stays on the live race board, with Live marked, but not on other boards', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['phoneNav'] });
    const { unmount } = renderAt('/boards/live-race');
    expect(await screen.findByRole('link', { name: 'Live' })).toHaveAttribute('aria-current', 'page');
    unmount();
    renderAt('/boards/overlay');
    expect(screen.queryByRole('navigation', { name: 'Spectator pages' })).not.toBeInTheDocument();
  });

  it('is absent while the switch is off, and on staff pages', async () => {
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: [] });
    const { unmount } = renderAt('/events');
    await vi.waitFor(() => expect(getPublicExperiments).toHaveBeenCalled());
    expect(screen.queryByRole('navigation', { name: 'Spectator pages' })).not.toBeInTheDocument();
    unmount();
    vi.mocked(getPublicExperiments).mockResolvedValue({ on: ['phoneNav'] });
    renderAt('/admin/events');
    expect(screen.queryByRole('navigation', { name: 'Spectator pages' })).not.toBeInTheDocument();
    // A staff page never even asks for the switch
    expect(getPublicExperiments).toHaveBeenCalledTimes(1);
  });
});
