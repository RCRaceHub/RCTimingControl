import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { DecoderSignalCard, type DecoderSignalDto } from './DecoderSignalCard';
import { merQuality } from './signalQuality';

let frame: DecoderSignalDto | null = null;
vi.mock('@/hooks/race-control/useStomp', () => ({
  useStomp: () => ({ data: frame }),
}));

const health = { noiseDbfs: -41.2, dcOffset: 5.1, framesReceived: 80, framesProcessed: 60, jitterP95Ms: 2.9 };
const passing = { transponderNumber: '1615544', rssiDb: -3.5, merDb: 12.4, hitCount: 64, passDurationUs: 89113 };

describe('DecoderSignalCard', () => {
  it('is not shown for a decoder that sends no readings', () => {
    frame = null;
    const { container } = render(<DecoderSignalCard />);
    expect(container).toBeEmptyDOMElement();
  });

  it('shows the decoder health and how the last car was heard', () => {
    frame = { health, passing: null };
    const { rerender } = render(<DecoderSignalCard />);
    expect(screen.getByText('-41.2 dBFS')).toBeInTheDocument();
    expect(screen.getByText('75%')).toBeInTheDocument();

    frame = { health: null, passing };
    rerender(<DecoderSignalCard />);
    expect(screen.getByText('Golden (12.4 dB)')).toBeInTheDocument();
    // the health reading from the earlier message is kept
    expect(screen.getByText('-41.2 dBFS')).toBeInTheDocument();
  });

  it('forgets everything when told it was cleared', () => {
    frame = { health, passing };
    const { rerender, container } = render(<DecoderSignalCard />);
    expect(screen.getByText('Signal (OpenStint)')).toBeInTheDocument();
    frame = { health: null, passing: null };
    rerender(<DecoderSignalCard />);
    expect(container).toBeEmptyDOMElement();
  });

  it('rates quality in OpenStint\'s bands', () => {
    expect(merQuality(2.9).label).toBe('Bad');
    expect(merQuality(5).label).toBe('Meh');
    expect(merQuality(8).label).toBe('Good');
    expect(merQuality(9.5).label).toBe('Golden');
  });
});
