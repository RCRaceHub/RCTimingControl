import { useRef, useState } from 'react';
import type { DragEvent, KeyboardEvent, PointerEvent } from 'react';
import type { DaySpanType } from '@/lib/adminApi';
import { cn } from '@/lib/utils';
import {
  MAX_SPAN_MINUTES, MIN_SPAN_MINUTES, SNAP_MINUTES, SPAN_DEFAULTS, formatMinute, snapMinutes,
} from './dayPlanTimes';

/** The drag type of a span being moved, so a drop of anything else is ignored. */
const SPAN_DRAG_TYPE = 'application/x-rctc-day-span';

interface TimelineSpan {
  type: DaySpanType;
  name: string | null;
  windowMinutes: number;
}

interface Props {
  spans: TimelineSpan[];
  startMinute: number;
  readOnly: boolean;
  onResize: (index: number, windowMinutes: number) => void;
  onMove: (from: number, to: number) => void;
}

/** A resize in progress: which span, where the pointer was, its window then, and how many minutes a pixel is. */
interface ResizeDrag {
  index: number;
  startX: number;
  startWindow: number;
  minutesPerPixel: number;
}

/**
 * The day as a bar: each span a block as wide as its target window. Drag a block's right edge (or press the arrow
 * keys on it) to change the window, and drag a block onto another to move it there. The number boxes and arrow
 * buttons below do the same for anyone who cannot drag.
 *
 * <p>A resize captures the pointer on the edge, so the browser sends every move, release or cancel (such as a touch
 * turning into a scroll) to it and nothing is left listening afterwards.
 */
export function DayTimeline({ spans, startMinute, readOnly, onResize, onMove }: Props) {
  const barRef = useRef<HTMLDivElement>(null);
  const resizeRef = useRef<ResizeDrag | null>(null);
  const [resizing, setResizing] = useState(false);
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const [dropOn, setDropOn] = useState<number | null>(null);
  const total = Math.max(1, spans.reduce((sum, s) => sum + s.windowMinutes, 0));
  // Each span's start: the day's start plus the windows before it
  const starts = spans.map((_, i) => startMinute + spans.slice(0, i).reduce((sum, s) => sum + s.windowMinutes, 0));

  const setWindow = (index: number, minutes: number) => {
    const next = Math.min(MAX_SPAN_MINUTES, Math.max(MIN_SPAN_MINUTES, minutes));
    if (next !== spans[index].windowMinutes) onResize(index, next);
  };

  const startResize = (event: PointerEvent<HTMLDivElement>, index: number) => {
    if (readOnly || event.button !== 0) return;
    event.preventDefault();
    event.stopPropagation();
    event.currentTarget.setPointerCapture(event.pointerId);
    // The scale is fixed when the drag starts, so the bar growing under the pointer does not run away from it
    const width = barRef.current?.getBoundingClientRect().width || 1;
    resizeRef.current = {
      index, startX: event.clientX, startWindow: spans[index].windowMinutes, minutesPerPixel: total / width,
    };
    setResizing(true);
  };

  const moveResize = (event: PointerEvent<HTMLDivElement>) => {
    const drag = resizeRef.current;
    if (!drag) return;
    setWindow(drag.index, snapMinutes(drag.startWindow + (event.clientX - drag.startX) * drag.minutesPerPixel));
  };

  const endResize = () => {
    resizeRef.current = null;
    setResizing(false);
  };

  const keyResize = (event: KeyboardEvent<HTMLDivElement>, index: number) => {
    const window = spans[index].windowMinutes;
    if (event.key === 'ArrowRight') {
      event.preventDefault();
      setWindow(index, (Math.floor(window / SNAP_MINUTES) + 1) * SNAP_MINUTES);
    } else if (event.key === 'ArrowLeft') {
      event.preventDefault();
      setWindow(index, (Math.ceil(window / SNAP_MINUTES) - 1) * SNAP_MINUTES);
    }
  };

  const startMove = (event: DragEvent<HTMLDivElement>, index: number) => {
    // Firefox only starts a drag that carries some data
    event.dataTransfer.setData(SPAN_DRAG_TYPE, String(index));
    event.dataTransfer.effectAllowed = 'move';
    setDragFrom(index);
  };

  const endMove = () => {
    setDragFrom(null);
    setDropOn(null);
  };

  return (
    <div
      ref={barRef}
      role="group"
      aria-label="Day timeline"
      className="flex w-full overflow-hidden rounded-md border bg-muted/40"
    >
      {spans.map((span, index) => {
        const label = span.name || SPAN_DEFAULTS[span.type].label;
        return (
          <div
            key={index}
            style={{ width: `${(span.windowMinutes / total) * 100}%` }}
            draggable={!readOnly && !resizing}
            onDragStart={e => startMove(e, index)}
            onDragOver={e => {
              if (dragFrom === null || !e.dataTransfer.types.includes(SPAN_DRAG_TYPE)) return;
              e.preventDefault();
              e.dataTransfer.dropEffect = 'move';
              setDropOn(index);
            }}
            onDragLeave={() => setDropOn(current => (current === index ? null : current))}
            onDrop={e => {
              e.preventDefault();
              if (dragFrom !== null && dragFrom !== index) onMove(dragFrom, index);
              endMove();
            }}
            onDragEnd={endMove}
            className={cn(
              'relative border-r bg-primary/15 px-2 py-1 text-xs last:border-r-0',
              !readOnly && 'cursor-grab',
              dropOn === index && dragFrom !== index && 'bg-primary/30',
              dragFrom === index && 'opacity-50',
            )}
          >
            <div className="truncate font-medium">{label}</div>
            <div className="truncate text-muted-foreground">{formatMinute(starts[index])}</div>
            {!readOnly && (
              <div
                role="separator"
                aria-orientation="vertical"
                aria-label={`Change the length of ${label}`}
                aria-valuenow={span.windowMinutes}
                aria-valuetext={`${span.windowMinutes} minutes`}
                aria-valuemin={MIN_SPAN_MINUTES}
                aria-valuemax={MAX_SPAN_MINUTES}
                tabIndex={0}
                draggable={false}
                onPointerDown={e => startResize(e, index)}
                onPointerMove={moveResize}
                onPointerUp={endResize}
                onPointerCancel={endResize}
                onLostPointerCapture={endResize}
                onKeyDown={e => keyResize(e, index)}
                className="absolute right-0 top-0 h-full w-2 touch-none cursor-col-resize bg-primary/40 hover:bg-primary focus-visible:bg-primary"
              />
            )}
          </div>
        );
      })}
    </div>
  );
}
