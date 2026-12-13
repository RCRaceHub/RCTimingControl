import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';

import { PublicTabBar } from './PublicTabBar';

function renderAt(path: string) {
  return render(<MemoryRouter initialEntries={[path]}><PublicTabBar /></MemoryRouter>);
}

describe('PublicTabBar', () => {
  it('shows the tabs on a public page, marking the current one', () => {
    renderAt('/results/12');
    expect(screen.getByRole('link', { name: 'Results' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('link', { name: 'Schedule' })).toHaveAttribute('href', '/events');
    expect(screen.getByRole('link', { name: 'Live' })).toHaveAttribute('href', '/boards/live-race');
    expect(screen.getByRole('link', { name: 'Practice' })).toHaveAttribute('href', '/practice');
  });

  it('marks the Practice tab on the practice page', () => {
    renderAt('/practice');
    expect(screen.getByRole('link', { name: 'Practice' })).toHaveAttribute('aria-current', 'page');
  });

  it('stays on the live race board, with Live marked, but not on other boards', () => {
    const { unmount } = renderAt('/boards/live-race');
    expect(screen.getByRole('link', { name: 'Live' })).toHaveAttribute('aria-current', 'page');
    unmount();
    renderAt('/boards/overlay');
    expect(screen.queryByRole('navigation', { name: 'Spectator pages' })).not.toBeInTheDocument();
  });

  it('is absent on staff pages', () => {
    renderAt('/admin/events');
    expect(screen.queryByRole('navigation', { name: 'Spectator pages' })).not.toBeInTheDocument();
  });
});
