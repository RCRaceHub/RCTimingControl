import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderHook } from '@testing-library/react';

import { useQuickAddEntry } from './useQuickAddEntry';

const mutateAsync = vi.fn();
let competitors: { id: number; displayName: string }[] | undefined;
vi.mock('@/hooks/admin/useAdminCompetitors', () => ({ useAdminCompetitorsList: () => ({ data: competitors }) }));
vi.mock('@/hooks/admin/useAdminEntries', () => ({ useCreateWalkInEntry: () => ({ mutateAsync }) }));

describe('useQuickAddEntry', () => {
  beforeEach(() => {
    mutateAsync.mockReset();
    competitors = [{ id: 1, displayName: 'Sam Speed' }];
  });

  it('enters an existing driver by id when exactly one has the name', async () => {
    mutateAsync.mockResolvedValue({ warnings: ['w'] });
    const { result } = renderHook(() => useQuickAddEntry(5, 11));
    expect(await result.current.add(' sam  speed', '123')).toEqual({ ok: true, warnings: ['w'] });
    expect(mutateAsync).toHaveBeenCalledWith({ competitorId: 1, primaryTransponder: '123' });
  });

  it('makes a new driver for an unknown name', async () => {
    mutateAsync.mockResolvedValue({ warnings: [] });
    const { result } = renderHook(() => useQuickAddEntry(5, 11));
    await result.current.add('Ruth Chassis', '9');
    expect(mutateAsync).toHaveBeenCalledWith({ competitorName: 'Ruth Chassis', primaryTransponder: '9' });
  });

  it('refuses a name two drivers share, and waits for the list', async () => {
    competitors = [{ id: 1, displayName: 'John Smith' }, { id: 2, displayName: 'John  Smith' }];
    const { result, rerender } = renderHook(() => useQuickAddEntry(5, 11));
    expect(await result.current.add('John Smith', '1')).toMatchObject({ ok: false });
    competitors = undefined;
    rerender();
    expect(await result.current.add('Sam Speed', '1')).toMatchObject({ ok: false });
    expect(mutateAsync).not.toHaveBeenCalled();
  });
});
