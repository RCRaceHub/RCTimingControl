import { fireEvent, render, screen } from '@testing-library/react';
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
    championship: 'Club champs',
    drivers: [
      { entryId: 1, displayName: 'Ann', rank: 1, bestRank: 1, worstRank: 2, projectedFinal: 'A', bestFinal: 'A', worstFinal: 'A', locked: true, canBump: false, champNow: 1, champProjected: 1, needs: [{ position: 1, worstPlace: 2 }] },
      { entryId: 2, displayName: 'Bob', rank: 8, bestRank: 5, worstRank: 11, projectedFinal: 'A', bestFinal: 'A', worstFinal: 'B', locked: false, canBump: false, champNow: 3, champProjected: 2, needs: [{ position: 1, worstPlace: 0 }, { position: 2, worstPlace: 4 }] },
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

  it('shows the championship position and what a driver needs when clicked', async () => {
    flag.on = true;
    renderPanel();
    fireEvent.click(await screen.findByText('Bob'));
    expect(screen.getByText(/now 3rd/)).toBeInTheDocument();
    expect(screen.getByText(/To finish 2nd or better: 4th or better/)).toBeInTheDocument();
    expect(screen.getByText(/To finish 1st or better: not possible/)).toBeInTheDocument();
  });

  it('shows nothing while the experiment switch is off', () => {
    flag.on = false;
    const { container } = renderPanel();
    expect(container).toBeEmptyDOMElement();
  });
});
