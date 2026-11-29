import { createEvent, fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { DayTimeline } from './DayTimeline';

const spans = [
  { type: 'QUALIFYING' as const, name: null, windowMinutes: 60 },
  { type: 'FINALS' as const, name: null, windowMinutes: 120 },
];

function setup(readOnly = false) {
  const onResize = vi.fn();
  const onMove = vi.fn();
  render(<DayTimeline spans={spans} startMinute={540} readOnly={readOnly} onResize={onResize} onMove={onMove} />);
  return { onResize, onMove };
}

describe('DayTimeline', () => {
  it('shows each span with its start time', () => {
    setup();

    expect(screen.getByText('Qualifying')).toBeInTheDocument();
    expect(screen.getByText('09:00')).toBeInTheDocument();
    expect(screen.getByText('10:00')).toBeInTheDocument();
  });

  it('changes a span by five minutes with the arrow keys on its edge', () => {
    const { onResize } = setup();

    fireEvent.keyDown(screen.getByLabelText('Change the length of Qualifying'), { key: 'ArrowRight' });
    fireEvent.keyDown(screen.getByLabelText('Change the length of Finals'), { key: 'ArrowLeft' });

    expect(onResize).toHaveBeenNthCalledWith(1, 0, 65);
    expect(onResize).toHaveBeenNthCalledWith(2, 1, 115);
  });

  it('moves a span when it is dropped on another', () => {
    const { onMove } = setup();
    const blocks = screen.getByLabelText('Day timeline').children;

    fireEvent(blocks[0], createEvent.dragStart(blocks[0]));
    fireEvent(blocks[1], createEvent.dragOver(blocks[1]));
    fireEvent(blocks[1], createEvent.drop(blocks[1]));

    expect(onMove).toHaveBeenCalledWith(0, 1);
  });

  it('cannot be changed by a referee', () => {
    const { onResize } = setup(true);

    expect(screen.queryByLabelText('Change the length of Qualifying')).not.toBeInTheDocument();
    expect(onResize).not.toHaveBeenCalled();
  });
});
