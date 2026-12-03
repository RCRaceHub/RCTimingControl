import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { MarshalLapStepper } from './MarshalLapStepper';
import { marshalAdjustment } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', () => ({ marshalAdjustment: vi.fn().mockResolvedValue(undefined) }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

function renderStepper(laps = 6) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={qc}>
      <MarshalLapStepper raceId={7} entryId={11} driverName="Sam Speed" laps={laps} />
    </QueryClientProvider>,
  );
}

describe('MarshalLapStepper', () => {
  beforeEach(() => vi.clearAllMocks());

  it('adds a lap with one click', async () => {
    renderStepper();

    fireEvent.click(screen.getByRole('button', { name: 'Add a lap to Sam Speed' }));

    await waitFor(() => expect(marshalAdjustment).toHaveBeenCalledWith(7, { entryId: 11, lapDelta: 1 }));
  });

  it('takes a lap off with one click', async () => {
    renderStepper();

    fireEvent.click(screen.getByRole('button', { name: 'Take a lap off Sam Speed' }));

    await waitFor(() => expect(marshalAdjustment).toHaveBeenCalledWith(7, { entryId: 11, lapDelta: -1 }));
  });

  it('cannot take a lap off a car with none', () => {
    renderStepper(0);

    expect(screen.getByRole('button', { name: 'Take a lap off Sam Speed' })).toBeDisabled();
  });
});
