import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { ReportDialog } from './ReportDialog';
import { raiseIncident, applyPenalty } from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/lib/raceControlApi')>()),
  raiseIncident: vi.fn().mockResolvedValue(undefined),
  applyPenalty: vi.fn().mockResolvedValue(undefined),
}));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const DRIVERS = [
  { entryId: 11, driverName: 'Sam Speed', carNumber: '4' },
  { entryId: 12, driverName: 'Ruth Chassis', carNumber: '7' },
];

function renderDialog(defaultEntryId?: number) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const onOpenChange = vi.fn();
  render(
    <QueryClientProvider client={qc}>
      <ReportDialog open onOpenChange={onOpenChange} raceId={7} eventId={3} drivers={DRIVERS} defaultEntryId={defaultEntryId} />
    </QueryClientProvider>,
  );
  return onOpenChange;
}

describe('ReportDialog', () => {
  beforeEach(() => vi.clearAllMocks());

  it('records a note-only incident from a reason chip without typing', async () => {
    const onOpenChange = renderDialog(11);

    expect(screen.getByText('Report: #4 Sam Speed')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Cut track' }));
    fireEvent.click(screen.getByRole('button', { name: 'Record' }));

    await waitFor(() => expect(raiseIncident).toHaveBeenCalledWith(7,
      { entryId: 11, incidentType: 'SHORTCUT', description: 'Cut track' }));
    expect(applyPenalty).not.toHaveBeenCalled();
    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
  });

  it('records the incident and applies a time penalty with the reason as its text', async () => {
    renderDialog(11);

    fireEvent.click(screen.getByRole('button', { name: 'Contact' }));
    fireEvent.click(screen.getByRole('button', { name: '5 s' }));
    fireEvent.click(screen.getByRole('button', { name: 'Record and apply 5 s' }));

    await waitFor(() => expect(applyPenalty).toHaveBeenCalledWith(7,
      { entryId: 11, penaltyType: 'TIME', value: 5, reason: 'Contact' }));
    expect(raiseIncident).toHaveBeenCalledWith(7, { entryId: 11, incidentType: 'COLLISION', description: 'Contact' });
  });

  it('needs a driver and a reason before it can record, and text for Other', () => {
    renderDialog();

    expect(screen.getByRole('button', { name: 'Record' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: /Ruth Chassis/ }));
    fireEvent.click(screen.getByRole('button', { name: 'Other' }));
    expect(screen.getByRole('button', { name: 'Record' })).toBeDisabled();

    fireEvent.change(screen.getByLabelText('What happened'), { target: { value: 'Marshal hit' } });
    expect(screen.getByRole('button', { name: 'Record' })).toBeEnabled();
  });
});
