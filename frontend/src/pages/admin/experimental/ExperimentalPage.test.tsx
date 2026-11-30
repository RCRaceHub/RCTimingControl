import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import ExperimentalPage from './ExperimentalPage';
import { adminApi } from '@/lib/adminApi';

vi.mock('@/lib/adminApi', () => ({ adminApi: { experimental: { get: vi.fn(), save: vi.fn() } } }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const api = vi.mocked(adminApi, true);

const TRYOUT = { key: 'tryout', label: 'Try-out', description: 'A feature in test', enabled: false };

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

  it('says so when nothing is in test', async () => {
    api.experimental.get.mockResolvedValue({ features: [] });
    renderPage();

    expect(await screen.findByText('Nothing is in test right now.')).toBeInTheDocument();
    expect(screen.queryByRole('switch')).not.toBeInTheDocument();
  });

  it('lists each feature in test, switched off by default', async () => {
    api.experimental.get.mockResolvedValue({ features: [TRYOUT] });
    renderPage();

    expect(await screen.findByText('A feature in test')).toBeInTheDocument();
    expect(screen.getByRole('switch')).toHaveAttribute('aria-checked', 'false');
  });

  it('saves every feature switch when one is turned on', async () => {
    api.experimental.get.mockResolvedValue({ features: [TRYOUT, { ...TRYOUT, key: 'other', label: 'Other' }] });
    api.experimental.save.mockResolvedValue({ features: [{ ...TRYOUT, enabled: true }] });
    renderPage();

    fireEvent.click((await screen.findAllByRole('switch'))[0]);

    await waitFor(() => expect(api.experimental.save).toHaveBeenCalledWith({ tryout: true, other: false }));
  });

  it('offers a retry when the settings cannot be loaded', async () => {
    api.experimental.get.mockRejectedValue(new Error('down'));
    renderPage();

    expect(await screen.findByText('Could not load the experimental settings.')).toBeInTheDocument();
  });
});
