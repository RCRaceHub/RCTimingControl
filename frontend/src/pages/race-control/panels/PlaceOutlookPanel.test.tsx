import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { PlaceOutlookPanel } from './PlaceOutlookPanel';

const flag = vi.hoisted(() => ({ on: true }));
vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: () => flag.on }));
vi.mock('@/lib/raceControlApi', () => ({
  getPlaceOutlook: vi.fn().mockResolvedValue({
    available: true,
    roundsToRun: 1,
    hasFinals: true,
    drivers: [
      { entryId: 1, displayName: 'Ann', rank: 1, bestRank: 1, worstRank: 2, projectedFinal: 'A', bestFinal: 'A', worstFinal: 'A', locked: true, canBump: false },
      { entryId: 2, displayName: 'Bob', rank: 8, bestRank: 5, worstRank: 11, projectedFinal: 'A', bestFinal: 'A', worstFinal: 'B', locked: false, canBump: false },
    ],
  }),
}));

function renderPanel() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <PlaceOutlookPanel eventClassId={5} />
    </QueryClientProvider>,
  );
}

describe('PlaceOutlookPanel', () => {
  it('shows each driver with their range and final', async () => {
    flag.on = true;
    renderPanel();
    expect(await screen.findByText('Ann')).toBeInTheDocument();
    expect(screen.getByText('Locked A')).toBeInTheDocument();
    expect(screen.getByText('5-11')).toBeInTheDocument();
    expect(screen.getByText('Heading for A (A to B)')).toBeInTheDocument();
  });

  it('shows nothing while the experiment switch is off', () => {
    flag.on = false;
    const { container } = renderPanel();
    expect(container).toBeEmptyDOMElement();
  });
});
