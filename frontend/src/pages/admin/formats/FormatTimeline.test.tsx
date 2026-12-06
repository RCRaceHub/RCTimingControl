import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { FormatTimeline } from './FormatTimeline';
import { partSummary } from './partSummary';
import { defaultConfigFor } from '@/test/defaultsMock';

function renderTimeline(type: Parameters<typeof defaultConfigFor>[0]) {
  const onChange = vi.fn();
  render(<FormatTimeline value={defaultConfigFor(type)} onChange={onChange} />);
  return onChange;
}

vi.mock('@/hooks/admin/useAdminExperimental', () => ({ useExperimentFlag: () => false }));

vi.mock('@/hooks/admin/useAdminDefaults', async () => (await import('@/test/defaultsMock')).defaultsHooksMock);
vi.mock('@/hooks/admin/useAdminScoringSystems', () => ({ useScoringSystems: () => ({ data: [] }) }));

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

  it('showsATimedDurationOnlyUnderQualifying', () => {
    renderTimeline('TIMED');
    expect(screen.getByText('Duration (min)')).toBeInTheDocument();
    fireEvent.click(screen.getByTestId('format-part-finals'));
    expect(screen.queryByText('Duration (min)')).not.toBeInTheDocument();
  });

  it('movesBetweenBlocksWithTheArrowKeys', () => {
    renderTimeline('BUMP_UP');
    fireEvent.keyDown(screen.getByTestId('format-part-qualifying'), { key: 'ArrowRight' });
    expect(screen.getByTestId('format-part-finals')).toHaveAttribute('aria-selected', 'true');
  });

  it('summarisesEachPart', () => {
    expect(partSummary(defaultConfigFor('POINTS_FINALS'), 'class')).toBe('Scoring set by hand');
    expect(partSummary(defaultConfigFor('TIMED'), 'class')).toBe('');
    expect(partSummary(defaultConfigFor('BUMP_UP'), 'qualifying')).toBe('3 heats · 5 min · best 2');
    expect(partSummary(defaultConfigFor('SHIKABANE'), 'finals')).toBe('No mains');
  });
});
