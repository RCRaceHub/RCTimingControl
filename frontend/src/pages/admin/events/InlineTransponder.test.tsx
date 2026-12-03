import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { InlineTransponder } from './InlineTransponder';
import { swapTransponder } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', () => ({ swapTransponder: vi.fn() }));
vi.mock('@/hooks/race-control/raceControlQueryKeys', () => ({ raceControlQueryKeys: { all: ['rc'] } }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

function renderIt() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <InlineTransponder eventId={5} classId={11} entryId={7} current="111" driverName="Sam" />
    </QueryClientProvider>,
  );
}

describe('InlineTransponder', () => {
  beforeEach(() => vi.mocked(swapTransponder).mockReset());

  it('swaps the primary transponder on Enter', async () => {
    vi.mocked(swapTransponder).mockResolvedValue({} as never);
    renderIt();
    fireEvent.click(screen.getByRole('button', { name: 'Edit transponder of Sam' }));
    fireEvent.change(screen.getByLabelText('New transponder for Sam'), { target: { value: '222' } });
    fireEvent.submit(screen.getByLabelText('New transponder for Sam').closest('form')!);
    await waitFor(() => expect(swapTransponder).toHaveBeenCalledWith(5, 7, 'PRIMARY', '222'));
  });

  it('does nothing when the number is unchanged', () => {
    renderIt();
    fireEvent.click(screen.getByRole('button', { name: 'Edit transponder of Sam' }));
    fireEvent.submit(screen.getByLabelText('New transponder for Sam').closest('form')!);
    expect(swapTransponder).not.toHaveBeenCalled();
  });
});
