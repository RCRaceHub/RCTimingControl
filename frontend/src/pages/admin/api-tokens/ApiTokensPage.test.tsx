import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import ApiTokensPage from './ApiTokensPage';
import { adminApi } from '@/lib/adminApi';
import { HelpProvider } from '@/context/HelpContext';

vi.mock('@/lib/adminApi', () => ({ adminApi: { apiTokens: { list: vi.fn(), create: vi.fn(), revoke: vi.fn() } } }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const api = vi.mocked(adminApi, true);

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <HelpProvider>
        <ApiTokensPage />
      </HelpProvider>
    </QueryClientProvider>,
  );
}

const token = (over = {}) => ({
  id: 1, name: 'Club website', prefix: 'rct_AbCd', scopes: ['READ' as const], createdAt: '2026-10-04T10:00:00Z',
  expiresAt: null, lastUsedAt: null, revokedAt: null, ...over,
});

describe('ApiTokensPage', () => {
  beforeEach(() => vi.resetAllMocks());

  it('lists tokens by prefix, never a value, with their state', async () => {
    api.apiTokens.list.mockResolvedValue([
      token(),
      token({ id: 2, name: 'Old tool', revokedAt: '2026-10-05T10:00:00Z' }),
    ]);
    renderPage();

    expect(await screen.findByText('Club website')).toBeInTheDocument();
    expect(screen.getByText('(revoked)')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Revoke Club website' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Revoke Old tool' })).not.toBeInTheDocument();
  });

  it('makes a token and shows its value once', async () => {
    api.apiTokens.list.mockResolvedValue([]);
    api.apiTokens.create.mockResolvedValue({ token: token(), value: 'rct_secretvalue' });
    renderPage();

    fireEvent.change(await screen.findByLabelText('Name'), { target: { value: 'Club website' } });
    fireEvent.click(screen.getByLabelText(/Announcements/));
    fireEvent.click(screen.getByRole('button', { name: 'Make token' }));

    expect(await screen.findByLabelText('The new token')).toHaveTextContent('rct_secretvalue');
    expect(api.apiTokens.create.mock.calls[0][0]).toEqual({
      name: 'Club website', scopes: ['READ', 'AUDIO_ANNOUNCE'], expiresAt: null,
    });
    fireEvent.click(screen.getByRole('button', { name: 'Done' }));
    await waitFor(() => expect(screen.queryByLabelText('The new token')).not.toBeInTheDocument());
  });

  it('cannot make a token with no name or no scope', async () => {
    api.apiTokens.list.mockResolvedValue([]);
    renderPage();

    const make = await screen.findByRole('button', { name: 'Make token' });
    expect(make).toBeDisabled();
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'x' } });
    expect(make).toBeEnabled();
    fireEvent.click(screen.getByLabelText(/Read/));
    expect(make).toBeDisabled();
  });

  it('asks before revoking', async () => {
    api.apiTokens.list.mockResolvedValue([token()]);
    api.apiTokens.revoke.mockResolvedValue(undefined);
    renderPage();

    fireEvent.click(await screen.findByRole('button', { name: 'Revoke Club website' }));
    expect(api.apiTokens.revoke).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole('button', { name: 'Revoke' }));
    await waitFor(() => expect(api.apiTokens.revoke.mock.calls[0][0]).toBe(1));
  });
});
