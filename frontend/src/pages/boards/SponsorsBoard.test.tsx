import { describe, it, expect, vi, afterEach } from 'vitest';
import { act, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';

const state = vi.hoisted(() => ({ sponsors: [] as unknown[], nowNext: undefined as unknown }));
vi.mock('@/hooks/useBoardQueries', () => ({
  useSponsorsPageQuery: () => ({ data: state.sponsors, isPending: false, isError: false }),
  useNowNextQuery: () => ({ data: state.nowNext }),
}));
vi.mock('./BoardShell', () => ({
  BoardShell: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  BoardMessage: ({ children }: { children: React.ReactNode }) => <p>{children}</p>,
  BoardUnreachable: () => <p>unreachable</p>,
}));

import SponsorsBoard from './SponsorsBoard';
import { parseSeconds, sponsorPages } from './boardFormat';

const sponsor = (id: number, name: string) => ({ id, name, logoUrl: `/logos/${id}.png` });

afterEach(() => vi.useRealTimers());

describe('SponsorsBoard', () => {
  it('turns through the logos one at a time', () => {
    vi.useFakeTimers();
    state.sponsors = [sponsor(1, 'Acme'), sponsor(2, 'Bolt')];
    state.nowNext = undefined;
    render(<MemoryRouter initialEntries={['/boards/sponsors?seconds=5']}><SponsorsBoard /></MemoryRouter>);

    expect(screen.getByAltText('Acme logo')).toBeInTheDocument();
    act(() => { vi.advanceTimersByTime(5000); });
    expect(screen.getByAltText('Bolt logo')).toBeInTheDocument();
    act(() => { vi.advanceTimersByTime(5000); });
    expect(screen.getByAltText('Acme logo')).toBeInTheDocument();
  });

  it('shows six at a time in the grid layout', () => {
    state.sponsors = [1, 2, 3, 4, 5, 6, 7].map(i => sponsor(i, `S${i}`));
    render(<MemoryRouter initialEntries={['/boards/sponsors?layout=grid']}><SponsorsBoard /></MemoryRouter>);

    expect(screen.getAllByRole('img')).toHaveLength(6);
  });

  it('thanks people when there are no sponsors', () => {
    state.sponsors = [];
    render(<MemoryRouter><SponsorsBoard /></MemoryRouter>);

    expect(screen.getByText('Thank you for racing')).toBeInTheDocument();
  });

  it('names the next heat when it is known', () => {
    state.sponsors = [sponsor(1, 'Acme')];
    state.nowNext = { eventName: 'Club day', nextRace: { label: 'Final A' }, autoRun: null };
    render(<MemoryRouter><SponsorsBoard /></MemoryRouter>);

    expect(screen.getByTestId('sponsors-next')).toHaveTextContent('Next: Final A');
  });

  it('keeps the seconds between 2 and 60 and cuts pages by layout', () => {
    expect(parseSeconds('1')).toBe(8);
    expect(parseSeconds('61')).toBe(8);
    expect(parseSeconds('12')).toBe(12);
    expect(sponsorPages([sponsor(1, 'a'), sponsor(2, 'b')], false)).toHaveLength(2);
    expect(sponsorPages([sponsor(1, 'a'), sponsor(2, 'b')], true)).toHaveLength(1);
  });
});
