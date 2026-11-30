import { createEvent, fireEvent, render, screen } from '@testing-library/react';
import type { ReactNode } from 'react';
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

const summaries = [
  { classes: '2WD 10th · 4WD 10th', rules: 'Timed · 60 min' },
  { classes: '2WD 10th', rules: 'Bump-up · 120 min' },
];

function setup(readOnly = false, openIndex: number | null = null, editor?: ReactNode, foldOthers?: boolean) {
  const onResize = vi.fn();
  const onMove = vi.fn();
  const onOpen = vi.fn();
  const { rerender } = render(
    <DayTimeline
      spans={spans} summaries={summaries} startMinute={540} readOnly={readOnly} openIndex={openIndex}
      onOpen={onOpen} onResize={onResize} onMove={onMove} editor={editor} foldOthers={foldOthers}
    />,
  );
  return { onResize, onMove, onOpen, rerender };
}

describe('DayTimeline', () => {
  it('shows each span with its start time', () => {
    setup();

    expect(screen.getByText('Qualifying')).toBeInTheDocument();
    expect(screen.getByText('09:00')).toBeInTheDocument();
    expect(screen.getByText('10:00')).toBeInTheDocument();
  });

  it('says what is in each block', () => {
    setup();

    expect(screen.getByText('2WD 10th · 4WD 10th')).toBeInTheDocument();
    expect(screen.getByText('Bump-up · 120 min')).toBeInTheDocument();
  });

  it('opens a span when its block is clicked and closes it when it is clicked again', () => {
    const { onOpen, rerender } = setup();
    fireEvent.click(screen.getByRole('button', { name: 'Qualifying' }));
    expect(onOpen).toHaveBeenCalledWith(0);

    onOpen.mockClear();
    rerender(
      <DayTimeline spans={spans} summaries={summaries} startMinute={540} readOnly={false} openIndex={1}
        onOpen={onOpen} onResize={vi.fn()} onMove={vi.fn()} />,
    );
    fireEvent.keyDown(screen.getByRole('button', { name: 'Finals' }), { key: 'Enter' });
    expect(onOpen).toHaveBeenCalledWith(null);
  });

  it('puts the editor inside the open block and folds the others', () => {
    setup(false, 1, <div>Editor for finals</div>);

    expect(screen.getByText('Editor for finals')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Qualifying' })).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByLabelText('Change the length of Qualifying')).not.toBeInTheDocument();
  });

  it('keeps the other blocks full size and resizable around the open one on a wide window', () => {
    setup(false, 1, <div>Editor for finals</div>, false);

    expect(screen.getByText('Editor for finals')).toBeInTheDocument();
    expect(screen.getByText('Timed · 60 min')).toBeInTheDocument();
    expect(screen.getByLabelText('Change the length of Qualifying')).toBeInTheDocument();
  });

  it('closes the open editor with Escape, but not for an Escape meant for a menu inside it', () => {
    const { onOpen } = setup(false, 0, <div><div role="listbox"><button>Option</button></div></div>);

    fireEvent.keyDown(screen.getByText('Option'), { key: 'Escape' });
    expect(onOpen).not.toHaveBeenCalled();
    fireEvent.keyDown(screen.getByRole('group', { name: 'Qualifying' }), { key: 'Escape' });
    expect(onOpen).toHaveBeenCalledWith(null);
  });

  it('moves focus into the editor when a span opens', () => {
    const { rerender } = setup(false, null, undefined);
    rerender(
      <DayTimeline spans={spans} summaries={summaries} startMinute={540} readOnly={false} openIndex={0}
        onOpen={vi.fn()} onResize={vi.fn()} onMove={vi.fn()} editor={<div>Editor</div>} />,
    );

    expect(screen.getByRole('group', { name: 'Qualifying' })).toHaveFocus();
  });

  it('shows the open block with its time range', () => {
    setup(false, 0, <div>Editor</div>);

    expect(screen.getByText('09:00 to 10:00')).toBeInTheDocument();
  });

  it('changes a span by five minutes with the arrow keys on its edge', () => {
    const { onResize } = setup();

    fireEvent.keyDown(screen.getByLabelText('Change the length of Qualifying'), { key: 'ArrowDown' });
    fireEvent.keyDown(screen.getByLabelText('Change the length of Finals'), { key: 'ArrowUp' });

    expect(onResize).toHaveBeenNthCalledWith(1, 0, 65);
    expect(onResize).toHaveBeenNthCalledWith(2, 1, 115);
  });

  it('moves a span when it is dropped on another', () => {
    const { onMove } = setup();
    const blocks = screen.getAllByRole('button');

    const transfer = dataTransfer();
    fireEvent(blocks[0], createEvent.dragStart(blocks[0], { dataTransfer: transfer }));
    fireEvent(blocks[1], createEvent.dragOver(blocks[1], { dataTransfer: transfer }));
    fireEvent(blocks[1], createEvent.drop(blocks[1], { dataTransfer: transfer }));

    expect(onMove).toHaveBeenCalledWith(0, 1);
  });

  it('does not move a span dropped on itself, and ignores other drags', () => {
    const { onMove } = setup();
    const blocks = screen.getAllByRole('button');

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
        summaries={[{ classes: '', rules: '' }, { classes: '', rules: '' }]} openIndex={null} onOpen={vi.fn()}
        startMinute={540} readOnly={false} onResize={onResize} onMove={vi.fn()}
      />,
    );

    const handles = screen.getAllByRole('separator');
    fireEvent.keyDown(handles[0], { key: 'ArrowUp' });
    fireEvent.keyDown(handles[1], { key: 'ArrowDown' });

    expect(onResize).not.toHaveBeenCalled();
  });

  it('cannot be changed by a referee', () => {
    const { onResize, onMove } = setup(true);
    const blocks = screen.getAllByRole('button');

    expect(screen.queryByLabelText('Change the length of Qualifying')).not.toBeInTheDocument();
    expect(blocks[0].closest('[draggable]')).toHaveAttribute('draggable', 'false');
    fireEvent(blocks[1], createEvent.drop(blocks[1], { dataTransfer: dataTransfer() }));
    expect(onResize).not.toHaveBeenCalled();
    expect(onMove).not.toHaveBeenCalled();
  });
});
