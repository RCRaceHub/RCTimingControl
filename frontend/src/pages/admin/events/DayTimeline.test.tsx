import { createEvent, fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { DayTimeline } from './DayTimeline';

const spans = [
  { type: 'QUALIFYING' as const, name: null, windowMinutes: 60 },
  { type: 'FINALS' as const, name: null, windowMinutes: 120 },
];

/** A minimal stand-in for the browser's drag data, which jsdom does not provide. */
function dataTransfer() {
  const data: Record<string, string> = {};
  return {
    setData: (type: string, value: string) => { data[type] = value; },
    getData: (type: string) => data[type] ?? '',
    get types() { return Object.keys(data); },
    effectAllowed: 'none',
    dropEffect: 'none',
  };
}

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

    const transfer = dataTransfer();
    fireEvent(blocks[0], createEvent.dragStart(blocks[0], { dataTransfer: transfer }));
    fireEvent(blocks[1], createEvent.dragOver(blocks[1], { dataTransfer: transfer }));
    fireEvent(blocks[1], createEvent.drop(blocks[1], { dataTransfer: transfer }));

    expect(onMove).toHaveBeenCalledWith(0, 1);
  });

  it('does not move a span dropped on itself, and ignores other drags', () => {
    const { onMove } = setup();
    const blocks = screen.getByLabelText('Day timeline').children;

    const transfer = dataTransfer();
    fireEvent(blocks[0], createEvent.dragStart(blocks[0], { dataTransfer: transfer }));
    fireEvent(blocks[0], createEvent.drop(blocks[0], { dataTransfer: transfer }));

    expect(onMove).not.toHaveBeenCalled();
  });

  it('keeps a window between five minutes and a day with the arrow keys', () => {
    const onResize = vi.fn();
    render(
      <DayTimeline
        spans={[{ type: 'BREAK' as const, name: null, windowMinutes: 5 }, { type: 'BREAK' as const, name: null, windowMinutes: 1440 }]}
        startMinute={540} readOnly={false} onResize={onResize} onMove={vi.fn()}
      />,
    );

    const handles = screen.getAllByRole('separator');
    fireEvent.keyDown(handles[0], { key: 'ArrowLeft' });
    fireEvent.keyDown(handles[1], { key: 'ArrowRight' });

    expect(onResize).not.toHaveBeenCalled();
  });

  it('cannot be changed by a referee', () => {
    const { onResize, onMove } = setup(true);
    const blocks = screen.getByLabelText('Day timeline').children;

    expect(screen.queryByLabelText('Change the length of Qualifying')).not.toBeInTheDocument();
    expect(blocks[0]).toHaveAttribute('draggable', 'false');
    fireEvent(blocks[1], createEvent.drop(blocks[1], { dataTransfer: dataTransfer() }));
    expect(onResize).not.toHaveBeenCalled();
    expect(onMove).not.toHaveBeenCalled();
  });
});
