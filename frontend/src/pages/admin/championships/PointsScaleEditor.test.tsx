import { describe, it, expect, vi, beforeAll } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { PointsScaleEditor } from './PointsScaleEditor';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));
vi.mock('@/hooks/admin/useAdminChampionships', () => ({
  useReplacePointsScale: () => ({ mutateAsync: vi.fn(), isPending: false }),
}));
vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({
  useScoringSystems: () => ({
    data: [{
      id: 4, kind: 'CHAMPIONSHIP', name: 'Club season', builtIn: false,
      config: {
        type: 'PLACE_POINTS', bestX: null, bestY: null, tqBonusPoints: 0, aFinalWinnerBonusPoints: 0,
        showOverallTable: false, pointsScale: [{ position: 1, points: 25 }, { position: 2, points: 20 }],
      },
    }],
  }),
}));

describe('PointsScaleEditor', () => {
  beforeAll(() => {
    // jsdom has no scrollIntoView, which the select's options call
    Element.prototype.scrollIntoView = vi.fn();
  });

  it('fills the draft from a saved scoring system, and again when the same one is chosen twice', () => {
    render(<PointsScaleEditor championshipId={9} initialScale={[{ position: 1, points: 10 }]} />);

    fireEvent.click(screen.getByRole('combobox', { name: 'Start from a saved scoring system' }));
    fireEvent.click(screen.getByRole('option', { name: 'Club season' }));

    const points = screen.getAllByRole('spinbutton').map(i => (i as HTMLInputElement).value);
    expect(points).toEqual(['1', '25', '2', '20']);

    fireEvent.click(screen.getAllByRole('button', { name: /remove/i })[0] ?? screen.getAllByRole('button')[0]);
    fireEvent.click(screen.getByRole('combobox', { name: 'Start from a saved scoring system' }));
    fireEvent.click(screen.getByRole('option', { name: 'Club season' }));
    expect(screen.getAllByRole('spinbutton')).toHaveLength(4);
  });
});
