import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { FormatTimeline } from './FormatTimeline';
import { partSummary } from './partSummary';
import { defaultConfigFor } from './FormatConfigFields';

function renderTimeline(type: Parameters<typeof defaultConfigFor>[0]) {
  const onChange = vi.fn();
  render(
    <QueryClientProvider client={new QueryClient()}>
      <FormatTimeline value={defaultConfigFor(type)} onChange={onChange} />
    </QueryClientProvider>,
  );
  return onChange;
}

describe('FormatTimeline', () => {
  it('showsQualifyingSettingsFirstAndFinalsAfterAClick', () => {
    renderTimeline('BUMP_UP');
    expect(screen.getByText('Qualifying Heats')).toBeInTheDocument();
    expect(screen.queryByText('Bump Spots')).not.toBeInTheDocument();
    fireEvent.click(screen.getByTestId('format-part-finals'));
    expect(screen.getByText('Bump Spots')).toBeInTheDocument();
    expect(screen.queryByText('Qualifying Heats')).not.toBeInTheDocument();
  });

  it('givesPointsFinalsAClassBlockWithScoringAndLeavesItOutOfFinals', () => {
    renderTimeline('POINTS_FINALS');
    fireEvent.click(screen.getByTestId('format-part-class'));
    expect(screen.getByText('Scoring system')).toBeInTheDocument();
    fireEvent.click(screen.getByTestId('format-part-finals'));
    expect(screen.queryByText('Scoring system')).not.toBeInTheDocument();
    expect(screen.getByText('Finals Count')).toBeInTheDocument();
  });

  it('hasNoClassBlockForATimedFormat', () => {
    renderTimeline('TIMED');
    expect(screen.queryByTestId('format-part-class')).not.toBeInTheDocument();
  });

  it('summarisesEachPart', () => {
    expect(partSummary(defaultConfigFor('BUMP_UP'), 'qualifying')).toBe('3 heats · 5 min · best 2');
    expect(partSummary(defaultConfigFor('SHIKABANE'), 'finals')).toBe('No mains');
  });
});
