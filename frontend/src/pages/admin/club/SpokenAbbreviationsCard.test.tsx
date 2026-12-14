import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { SpokenAbbreviationsCard } from './SpokenAbbreviationsCard';

vi.mock('@/lib/audioApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/lib/audioApi')>()),
  getSpokenAbbreviations: vi.fn(),
  saveSpokenAbbreviations: vi.fn(),
  resetSpokenAbbreviations: vi.fn(),
}));
vi.mock('@/lib/audioOutput', () => ({ speakPreview: vi.fn() }));

import * as audioApi from '@/lib/audioApi';
import { speakPreview } from '@/lib/audioOutput';

function renderCard() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <SpokenAbbreviationsCard />
    </QueryClientProvider>,
  );
}

describe('SpokenAbbreviationsCard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(audioApi.getSpokenAbbreviations).mockResolvedValue([{ written: '2WD', spoken: 'two wheel drive' }]);
    vi.mocked(audioApi.saveSpokenAbbreviations).mockImplementation(async (e) => e);
  });

  it('lists the abbreviations and plays one', async () => {
    renderCard();

    expect(await screen.findByDisplayValue('two wheel drive')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Play 2WD' }));
    expect(speakPreview).toHaveBeenCalledWith('two wheel drive', 1);
  });

  it('saves an added abbreviation', async () => {
    renderCard();
    await screen.findByDisplayValue('2WD');

    fireEvent.click(screen.getByRole('button', { name: 'Add abbreviation' }));
    fireEvent.change(screen.getByLabelText('Written form 2'), { target: { value: 'Mod' } });
    fireEvent.change(screen.getByLabelText('Spoken form 2'), { target: { value: 'modified' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save abbreviations' }));

    await waitFor(() =>
      expect(vi.mocked(audioApi.saveSpokenAbbreviations).mock.calls[0][0]).toEqual([
        { written: '2WD', spoken: 'two wheel drive' },
        { written: 'Mod', spoken: 'modified' },
      ]),
    );
  });
});
