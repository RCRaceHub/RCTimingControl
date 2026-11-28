import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { UnknownTransponderHintText } from './TransponderHints';
import * as raceControlApi from '@/lib/raceControlApi';

vi.mock('@/lib/raceControlApi', async () => {
  const actual = await vi.importActual('@/lib/raceControlApi');
  return { ...actual, getTransponderHints: vi.fn() };
});

const mockGetTransponderHints = vi.mocked(raceControlApi.getTransponderHints);

function renderText() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <UnknownTransponderHintText raceId={1} transponderNumber="12345678" />
    </QueryClientProvider>,
  );
}

describe('UnknownTransponderHintText', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('names the best guess and counts the others', async () => {
    mockGetTransponderHints.mockResolvedValue([
      { kind: 'USED_BEFORE', entryId: 2, driverName: 'Jane Smith', carNumber: '7', detail: 'Used it before: Round 3' },
      { kind: 'PRACTICE', entryId: null, driverName: 'Old Driver', carNumber: null, detail: 'Named in practice' },
    ]);

    renderText();

    expect(await screen.findByText(/possible: Jane Smith/)).toHaveTextContent('+1');
  });

  it('shows nothing when no hint is found', async () => {
    mockGetTransponderHints.mockResolvedValue([]);

    const { container } = renderText();

    await vi.waitFor(() => expect(mockGetTransponderHints).toHaveBeenCalledWith(1, '12345678'));
    expect(container).toBeEmptyDOMElement();
  });

  it('shows nothing when the lookup fails', async () => {
    mockGetTransponderHints.mockRejectedValue(new Error('down'));

    const { container } = renderText();

    await vi.waitFor(() => expect(mockGetTransponderHints).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
