import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import PublicPracticePage from './PublicPracticePage';

const api = vi.hoisted(() => ({
  getPublicExperiments: vi.fn(),
  getPublicPractice: vi.fn(),
}));
vi.mock('@/lib/raceControlApi', async (orig) => ({ ...(await orig<object>()), getPublicExperiments: api.getPublicExperiments }));
vi.mock('@/lib/boardsApi', async (orig) => ({ ...(await orig<object>()), getPublicPractice: api.getPublicPractice }));

const table = {
  status: 'RUNNING', sessionName: 'Open practice', bestLapN: 5,
  rows: [
    { position: 1, name: 'Sam Lee', laps: 14, bestLapMs: 11820, bestConsecutiveNMs: 12000, lastLapMs: 12010, runs: 1 },
    { position: 2, name: 'Alex Rowe', laps: 12, bestLapMs: 11950, bestConsecutiveNMs: null, lastLapMs: 11950, runs: 1 },
  ],
};

function show() {
  render(<QueryClientProvider client={new QueryClient()}><PublicPracticePage /></QueryClientProvider>);
}

describe('PublicPracticePage', () => {
  it('says so when the experiment is off, and asks for no times', async () => {
    api.getPublicExperiments.mockResolvedValue({ on: [] });
    show();
    expect(await screen.findByText(/not switched on/i)).toBeInTheDocument();
    expect(api.getPublicPractice).not.toHaveBeenCalled();
  });

  it('lists the drivers and highlights the one typed in Find my name', async () => {
    api.getPublicExperiments.mockResolvedValue({ on: ['publicPractice'] });
    api.getPublicPractice.mockResolvedValue(table);
    show();
    expect(await screen.findByText('Sam Lee')).toBeInTheDocument();
    expect(screen.getByText('Running')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Find my name'), { target: { value: 'alex' } });

    expect(screen.getByText('Alex Rowe').closest('tr')).toHaveClass('font-semibold');
    expect(screen.getByText('Sam Lee').closest('tr')).not.toHaveClass('font-semibold');
  });

  it('does not say the page is off when the switch cannot be read', async () => {
    api.getPublicExperiments.mockRejectedValue(new Error('down'));
    show();
    expect(await screen.findByText(/could not check/i)).toBeInTheDocument();
    expect(screen.queryByText(/not switched on/i)).not.toBeInTheDocument();
  });

  it('shows a note when no practice has run', async () => {
    api.getPublicExperiments.mockResolvedValue({ on: ['publicPractice'] });
    api.getPublicPractice.mockResolvedValue({ status: 'NONE', sessionName: null, bestLapN: null, rows: [] });
    show();
    expect(await screen.findByText(/no practice has run/i)).toBeInTheDocument();
  });
});
