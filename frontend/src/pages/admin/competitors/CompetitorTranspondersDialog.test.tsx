import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { CompetitorSummaryDto, KnownTransponderDto } from '@/lib/adminApi';
import { CompetitorTranspondersDialog } from './CompetitorTranspondersDialog';

const { transponders, addTransponder, updateTransponder } = vi.hoisted(() => ({
  transponders: vi.fn(),
  addTransponder: vi.fn(),
  updateTransponder: vi.fn(),
}));
vi.mock('@/lib/adminApi', () => ({
  adminApi: { competitors: { transponders, addTransponder, updateTransponder } },
}));

const sam = { id: 4, displayName: 'Sam Lee' } as CompetitorSummaryDto;
const known = (over: Partial<KnownTransponderDto>): KnownTransponderDto => ({
  transponderNumber: '7654321', label: null, source: 'ENTRY', active: true,
  firstSeenAt: '2026-11-01T10:00:00Z', lastSeenAt: '2026-12-14T10:00:00Z', ...over,
});

function renderDialog(canEdit: boolean) {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <CompetitorTranspondersDialog competitor={sam} canEdit={canEdit} onOpenChange={vi.fn()} />
    </QueryClientProvider>,
  );
}

describe('CompetitorTranspondersDialog', () => {
  beforeEach(() => {
    transponders.mockReset();
    addTransponder.mockReset();
    updateTransponder.mockReset();
  });

  it('lists every number with where it came from', async () => {
    transponders.mockResolvedValue([known({}), known({ transponderNumber: '5550009', source: 'PRACTICE', active: false })]);
    renderDialog(false);

    expect(await screen.findByText('7654321')).toBeInTheDocument();
    expect(screen.getByText('Event entry')).toBeInTheDocument();
    expect(screen.getByText('Practice')).toBeInTheDocument();
    expect(screen.getByText('No longer in use')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add/ })).toBeNull();
  });

  it('adds a number by hand and marks one as no longer in use', async () => {
    transponders.mockResolvedValue([known({})]);
    addTransponder.mockResolvedValue([known({}), known({ transponderNumber: '777', source: 'MANUAL' })]);
    updateTransponder.mockResolvedValue([known({ active: false })]);
    renderDialog(true);

    await screen.findByText('7654321');
    fireEvent.change(screen.getByLabelText('Number'), { target: { value: '777' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add' }));
    await waitFor(() => expect(addTransponder).toHaveBeenCalledWith(4, '777', undefined));
    expect(await screen.findByText('777')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Remove transponder 7654321/ }));
    await waitFor(() => expect(updateTransponder).toHaveBeenCalledWith(4, '7654321', { active: false }));
  });
});
