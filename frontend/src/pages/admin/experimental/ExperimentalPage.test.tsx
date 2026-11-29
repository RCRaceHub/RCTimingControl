import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import ExperimentalPage from './ExperimentalPage';
import { adminApi } from '@/lib/adminApi';

vi.mock('@/lib/adminApi', () => ({ adminApi: { experimental: { get: vi.fn(), save: vi.fn() } } }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const api = vi.mocked(adminApi, true);

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <ExperimentalPage />
    </QueryClientProvider>,
  );
}

describe('ExperimentalPage', () => {
  beforeEach(() => vi.resetAllMocks());

  it('shows the day planner switched off by default', async () => {
    api.experimental.get.mockResolvedValue({ dayPlanner: false });
    renderPage();

    const toggle = await screen.findByRole('switch');
    expect(toggle).toHaveAttribute('aria-checked', 'false');
  });

  it('saves the switch when it is turned on', async () => {
    api.experimental.get.mockResolvedValue({ dayPlanner: false });
    api.experimental.save.mockResolvedValue({ dayPlanner: true });
    renderPage();

    fireEvent.click(await screen.findByRole('switch'));

    await waitFor(() => expect(api.experimental.save).toHaveBeenCalledWith({ dayPlanner: true }));
  });

  it('offers a retry when the settings cannot be loaded', async () => {
    api.experimental.get.mockRejectedValue(new Error('down'));
    renderPage();

    expect(await screen.findByText('Could not load the experimental settings.')).toBeInTheDocument();
  });
});
