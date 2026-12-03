import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import AdminPanelLayout from './AdminPanelLayout';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { HelpProvider } from '@/context/HelpContext';

const experimental = vi.hoisted(() => ({ features: [] as { key: string }[] }));
vi.mock('@/hooks/admin/useAdminExperimental', () => ({
  useExperimentalSettings: () => ({ data: { features: experimental.features } }),
  useExperimentFlag: (key: string) => experimental.features.some(f => f.key === key),
}));

// Mock useAuth to provide a basic admin user
vi.mock('@/hooks/useAuth', () => ({
  useAuth: () => ({
    user: {
      id: '1',
      email: 'admin@example.com',
      firstName: 'Admin',
      lastName: 'User',
      roles: ['ADMIN'],
    },
    logout: vi.fn(),
    isLoading: false,
    login: vi.fn(),
    setAuthFromToken: vi.fn(),
  }),
}));

describe('AdminPanelLayout', () => {
  it('renders Setup Wizard nav entry linking to /setup', () => {
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter initialEntries={['/admin']}>
          <HelpProvider>
            <AdminPanelLayout />
          </HelpProvider>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    // The desktop sidebar and the mobile shortcut bar both link to the wizard.
    const links = screen.getAllByRole('link', { name: /Setup Wizard/i });
    expect(links.length).toBeGreaterThan(0);
    for (const link of links) {
      expect(link.getAttribute('href')).toMatch(/\/setup$/);
    }
  });

  function renderLayout() {
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter initialEntries={['/admin']}>
          <HelpProvider>
            <AdminPanelLayout />
          </HelpProvider>
        </MemoryRouter>
      </QueryClientProvider>,
    );
  }

  describe('Experimental menu entry', () => {
    beforeEach(() => { experimental.features = []; });

    it('is hidden while nothing is in test', () => {
      renderLayout();

      expect(screen.queryByRole('link', { name: 'Experimental' })).not.toBeInTheDocument();
    });

    it('shows while a feature is in test', () => {
      experimental.features = [{ key: 'tryout' }];
      renderLayout();

      expect(screen.getByRole('link', { name: 'Experimental' })).toHaveAttribute('href', '/admin/experimental');
    });
  });

  it('shows a Print entry only while its experimental switch is on', () => {
    experimental.features = [];
    renderLayout();
    expect(screen.queryByRole('link', { name: 'Print' })).not.toBeInTheDocument();
  });

  it('lists the Print entry when its switch is on', () => {
    experimental.features = [{ key: 'printPage' }];
    renderLayout();
    expect(screen.getByRole('link', { name: 'Print' })).toHaveAttribute('href', '/admin/print');
  });

  it('regroups the menu into Meeting, People, Setup and System when its switch is on', () => {
    experimental.features = [{ key: 'menuGroups' }];
    renderLayout();
    for (const title of ['Meeting', 'People', 'Setup', 'System']) {
      expect(screen.getAllByText(title).length).toBeGreaterThan(0);
    }
    expect(screen.queryByText('Operations')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Backups' })).toHaveAttribute('href', '/admin/backups');
    expect(screen.getAllByRole('link', { name: 'Race control' })[0]).toHaveAttribute('href', '/admin/race-control');
  });
});
