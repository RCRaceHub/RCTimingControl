import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { RaceHubDayTemplateLinksPanel } from './RaceHubDayTemplateLinksPanel';
import { adminApi } from '@/lib/adminApi';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

vi.mock('@/lib/adminApi', () => ({
  adminApi: {
    raceHubFormats: { list: vi.fn() },
    raceHubDayTemplateLinks: { list: vi.fn(), link: vi.fn() },
    dayTemplates: { list: vi.fn() },
  },
}));

// Radix Select renders in a portal that jsdom cannot drive; use a native <select> instead
vi.mock('@/components/ui/select', () => ({
  Select: ({ children, value, onValueChange }: {
    children: React.ReactNode; value?: string; onValueChange?: (v: string) => void;
  }) => (
    <select value={value ?? ''} onChange={e => onValueChange?.(e.target.value)}>{children}</select>
  ),
  SelectTrigger: ({ children }: { children: React.ReactNode }) => <>{children}</>,
  SelectValue: () => null,
  SelectContent: ({ children }: { children: React.ReactNode }) => <>{children}</>,
  SelectItem: ({ children, value }: { children: React.ReactNode; value: string }) => (
    <option value={value}>{children}</option>
  ),
}));

const api = vi.mocked(adminApi, true);

function renderPanel() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <RaceHubDayTemplateLinksPanel />
    </QueryClientProvider>,
  );
}

describe('RaceHubDayTemplateLinksPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.raceHubFormats.list.mockResolvedValue({
      formats: [{ id: 'f1', name: 'Club day', active: true, linkedTemplateId: null }],
      error: null,
    });
    api.raceHubDayTemplateLinks.list.mockResolvedValue({});
    api.dayTemplates.list.mockResolvedValue([
      { id: 9, name: 'Standard day', description: null, dayCount: 1, spanCount: 3, groupCount: 2,
        createdAt: '', updatedAt: '', body: null },
    ]);
    api.raceHubDayTemplateLinks.link.mockResolvedValue(undefined as never);
  });

  it('links a RaceHub format to a day template', async () => {
    renderPanel();

    fireEvent.change(await screen.findByRole('combobox'), { target: { value: '9' } });

    await waitFor(() => expect(api.raceHubDayTemplateLinks.link).toHaveBeenCalledWith('f1', 9));
  });

  it('removes a link by choosing not linked', async () => {
    api.raceHubDayTemplateLinks.list.mockResolvedValue({ f1: 9 });
    renderPanel();

    const select = await screen.findByRole('combobox');
    await waitFor(() => expect(select).toHaveValue('9'));
    fireEvent.change(select, { target: { value: 'none' } });

    await waitFor(() => expect(api.raceHubDayTemplateLinks.link).toHaveBeenCalledWith('f1', null));
  });
});
