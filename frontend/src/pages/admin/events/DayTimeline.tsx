import { useRef, useState } from 'react';
import type { DaySpanType } from '@/lib/adminApi';
import { cn } from '@/lib/utils';
import { MIN_SPAN_MINUTES, SNAP_MINUTES, SPAN_DEFAULTS, formatMinute, snapMinutes } from './dayPlanTimes';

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

/**
 * The day as a bar: each span a block as wide as its target window. Drag a block's right edge (or press the arrow
 * keys on it) to change the window, and drag a block onto another to move it there. The number boxes and arrow
 * buttons below do the same for anyone who cannot drag.
 */
export function DayTimeline({ spans, startMinute, readOnly, onResize, onMove }: Props) {
  const barRef = useRef<HTMLDivElement>(null);
  const [resizing, setResizing] = useState<number | null>(null);
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const [dropOn, setDropOn] = useState<number | null>(null);
  const total = Math.max(1, spans.reduce((sum, s) => sum + s.windowMinutes, 0));
  // Each span's start: the day's start plus the windows before it
  const starts = spans.map((_, i) => startMinute + spans.slice(0, i).reduce((sum, s) => sum + s.windowMinutes, 0));

  const startResize = (event: React.PointerEvent, index: number) => {
    if (readOnly) return;
    event.preventDefault();
    event.stopPropagation();
    const width = barRef.current?.getBoundingClientRect().width || 1;
    const startX = event.clientX;
    const startWindow = spans[index].windowMinutes;
    // The scale is fixed when the drag starts, so the bar growing under the pointer does not run away from it
    const minutesPerPixel = total / width;
    setResizing(index);
    const move = (e: PointerEvent) => {
      onResize(index, Math.max(MIN_SPAN_MINUTES, snapMinutes(startWindow + (e.clientX - startX) * minutesPerPixel)));
    };
    const stop = () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', stop);
      setResizing(null);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', stop);
  };

  return (
    <div ref={barRef} className="flex w-full overflow-hidden rounded-md border bg-muted/40" aria-label="Day timeline">
      {spans.map((span, index) => {
        const start = starts[index];
        const label = span.name || SPAN_DEFAULTS[span.type].label;
        return (
          <div
            key={index}
            style={{ width: `${(span.windowMinutes / total) * 100}%` }}
            draggable={!readOnly && resizing === null}
            onDragStart={() => setDragFrom(index)}
            onDragOver={e => { if (dragFrom !== null) { e.preventDefault(); setDropOn(index); } }}
            onDrop={e => {
              e.preventDefault();
              if (dragFrom !== null) onMove(dragFrom, index);
              setDragFrom(null);
              setDropOn(null);
            }}
            onDragEnd={() => { setDragFrom(null); setDropOn(null); }}
            className={cn(
              'relative min-w-[2.5rem] border-r bg-primary/15 px-2 py-1 text-xs last:border-r-0',
              !readOnly && 'cursor-grab',
              dropOn === index && dragFrom !== index && 'bg-primary/30',
              dragFrom === index && 'opacity-50',
            )}
          >
            <div className="truncate font-medium">{label}</div>
            <div className="truncate text-muted-foreground">{formatMinute(start)}</div>
            {!readOnly && (
              <div
                role="separator"
                aria-orientation="vertical"
                aria-label={`Change the length of ${label}`}
                aria-valuenow={span.windowMinutes}
                aria-valuemin={MIN_SPAN_MINUTES}
                tabIndex={0}
                onPointerDown={e => startResize(e, index)}
                onKeyDown={e => {
                  if (e.key === 'ArrowRight') { e.preventDefault(); onResize(index, span.windowMinutes + SNAP_MINUTES); }
                  if (e.key === 'ArrowLeft') {
                    e.preventDefault();
                    onResize(index, Math.max(MIN_SPAN_MINUTES, span.windowMinutes - SNAP_MINUTES));
                  }
                }}
                className="absolute right-0 top-0 h-full w-2 cursor-col-resize bg-primary/40 hover:bg-primary focus-visible:bg-primary"
              />
            )}
          </div>
        );
      })}
    </div>
  );
}
