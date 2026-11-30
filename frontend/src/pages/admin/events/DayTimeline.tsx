import { ChevronDown, ChevronRight } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import type { DragEvent, KeyboardEvent, PointerEvent, ReactNode } from 'react';
import type { DaySpanType } from '@/lib/adminApi';
import { cn } from '@/lib/utils';
import {
  MAX_SPAN_MINUTES, MIN_SPAN_MINUTES, SNAP_MINUTES, formatMinute, snapMinutes, spanLabel,
} from './dayPlanTimes';
import type { SpanSummary } from './daySpanSummary';

/** The drag type of a span being moved, so a drop of anything else is ignored. */
const SPAN_DRAG_TYPE = 'application/x-rctc-day-span';

/** How tall a block is for each minute of its window, and the least it is, so its summary always fits. */
const PIXELS_PER_MINUTE = 1.2;
const MIN_BLOCK_PIXELS = 56;

export const TYPE_COLOURS: Record<DaySpanType, string> = {
  FREE_PRACTICE: 'border-info/40 bg-info/10',
  SEEDED_PRACTICE: 'border-info/40 bg-info/15',
  QUALIFYING: 'border-success/40 bg-success/15',
  FINALS: 'border-warning/50 bg-warning/15',
  ONE_OFF: 'border-primary/40 bg-primary/10',
  BREAK: 'border-border bg-muted',
};

interface TimelineSpan {
  type: DaySpanType;
  name: string | null;
  windowMinutes: number;
  seedsQualifying?: boolean;
}

interface Props {
  spans: TimelineSpan[];
  /** What each block says, in span order. */
  summaries: SpanSummary[];
  startMinute: number;
  readOnly: boolean;
  /** The span that is open, or null when none is. */
  openIndex: number | null;
  onOpen: (index: number | null) => void;
  onResize: (index: number, windowMinutes: number) => void;
  onMove: (from: number, to: number) => void;
  /** The open span's editor, shown inside its own block so the timeline stays one column. */
  editor?: ReactNode;
  /**
   * Fold every block but the open one to a single line, to keep the page short on a narrow window. On a wide one the
   * other blocks keep their full size and length handles. The open block itself grows to fit its editor and has no
   * length handle (its window is a box in the editor). Defaults to true, the narrow window's behaviour.
   */
  foldOthers?: boolean;
}

/** A resize in progress: which span, where the pointer was, and its window then. */
interface ResizeDrag {
  index: number;
  startY: number;
  startHeight: number;
}

/**
 * The day as a vertical timeline: a row per span with its start time on the left and a block as tall as its window
 * (never shorter than {@link MIN_BLOCK_PIXELS}). A block says what is in it. Click it to open its editor; drag its
 * bottom edge (or press the arrow keys on it) to change the window, and drag a block onto another to move it there.
 * The number boxes and arrow buttons in the editor do the same for anyone who cannot drag.
 *
 * <p>A resize captures the pointer on the edge, so the browser sends every move, release or cancel (such as a touch
 * turning into a scroll) to it and nothing is left listening afterwards.
 */
export function DayTimeline({
  spans, summaries, startMinute, readOnly, openIndex, onOpen, onResize, onMove, editor, foldOthers = true,
}: Props) {
  const resizeRef = useRef<ResizeDrag | null>(null);
  // The open block's editor and each block's button, so focus follows the open span and returns to it on close
  const editorRef = useRef<HTMLDivElement | null>(null);
  const blockRefs = useRef<(HTMLDivElement | null)[]>([]);
  const previousOpen = useRef<number | null>(null);
  const [resizing, setResizing] = useState(false);
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const [dropOn, setDropOn] = useState<number | null>(null);
  // Each span's start: the day's start plus the windows before it
  const starts = spans.map((_, i) => startMinute + spans.slice(0, i).reduce((sum, s) => sum + s.windowMinutes, 0));
  const folded = foldOthers && editor !== undefined && openIndex !== null;

  // Opening moves focus into the editor; closing puts it back on the block that was open
  useEffect(() => {
    if (openIndex !== null && editor !== undefined) {
      editorRef.current?.focus();
    } else if (previousOpen.current !== null) {
      blockRefs.current[previousOpen.current]?.focus();
    }
    previousOpen.current = openIndex;
  }, [openIndex, editor !== undefined]); // eslint-disable-line react-hooks/exhaustive-deps

  const setWindow = (index: number, minutes: number) => {
    const next = Math.min(MAX_SPAN_MINUTES, Math.max(MIN_SPAN_MINUTES, minutes));
    if (next !== spans[index].windowMinutes) onResize(index, next);
  };

  const startResize = (event: PointerEvent<HTMLDivElement>, index: number) => {
    if (readOnly || event.button !== 0) return;
    event.preventDefault();
    event.stopPropagation();
    event.currentTarget.setPointerCapture(event.pointerId);
    resizeRef.current = { index, startY: event.clientY, startHeight: Math.max(MIN_BLOCK_PIXELS, spans[index].windowMinutes * PIXELS_PER_MINUTE) };
    setResizing(true);
  };

  const moveResize = (event: PointerEvent<HTMLDivElement>) => {
    const drag = resizeRef.current;
    if (!drag) return;
    setWindow(drag.index, snapMinutes((drag.startHeight + event.clientY - drag.startY) / PIXELS_PER_MINUTE));
  };

  const endResize = () => {
    resizeRef.current = null;
    setResizing(false);
  };

  const keyResize = (event: KeyboardEvent<HTMLDivElement>, index: number) => {
    const window = spans[index].windowMinutes;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setWindow(index, (Math.floor(window / SNAP_MINUTES) + 1) * SNAP_MINUTES);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setWindow(index, (Math.ceil(window / SNAP_MINUTES) - 1) * SNAP_MINUTES);
    }
  };

  const keyBlock = (event: KeyboardEvent<HTMLDivElement>, index: number) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onOpen(openIndex === index ? null : index);
    } else if (event.key === 'Escape' && openIndex !== null) {
      onOpen(null);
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
    <div role="group" aria-label="Day timeline" className="flex flex-col gap-1">
      {spans.map((span, index) => {
        const label = spanLabel(span);
        const summary = summaries[index];
        const open = openIndex === index;
        const showEditor = open && editor !== undefined;
        const mini = folded && !open;
        return (
          <div key={index} className="flex gap-3">
            <div className="w-12 shrink-0 pt-2 text-xs tabular-nums text-muted-foreground">{formatMinute(starts[index])}</div>
            <div
              style={showEditor ? undefined : {
                minHeight: mini ? undefined : Math.max(MIN_BLOCK_PIXELS, span.windowMinutes * PIXELS_PER_MINUTE),
              }}
              draggable={!readOnly && !resizing && !showEditor}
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
                'relative min-w-0 flex-1 rounded-md border px-3 text-left text-sm',
                mini ? 'py-1.5' : 'py-2',
                TYPE_COLOURS[span.type],
                !readOnly && !showEditor && 'cursor-grab',
                open && 'ring-2 ring-primary',
                dropOn === index && dragFrom !== index && 'ring-2 ring-primary/60',
                dragFrom === index && 'opacity-50',
              )}
            >
              {showEditor ? (
                <div
                  role="group"
                  aria-label={label}
                  ref={editorRef}
                  tabIndex={-1}
                  className="space-y-3 cursor-auto outline-none"
                  onKeyDown={e => {
                    // An Escape that closes a menu or dialog opened from the editor is not meant for the editor
                    const inPopup = e.target instanceof HTMLElement && e.target.closest('[role="listbox"],[role="dialog"],[role="menu"]');
                    if (e.key === 'Escape' && !e.defaultPrevented && !inPopup) onOpen(null);
                  }}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="flex items-center gap-1">
                      <ChevronDown className="h-4 w-4" aria-hidden />
                      <b>{label}</b>
                      <span className="text-xs text-muted-foreground">
                        {formatMinute(starts[index])} to {formatMinute(starts[index] + span.windowMinutes)}
                      </span>
                    </span>
                    <button type="button" className="text-xs underline" onClick={() => onOpen(null)}>Close</button>
                  </div>
                  {editor}
                </div>
              ) : (
                <div
                  role="button"
                  ref={el => { blockRefs.current[index] = el; }}
                  tabIndex={0}
                  aria-expanded={open}
                  aria-label={label}
                  aria-describedby={`span-summary-${index}`}
                  onClick={() => onOpen(open ? null : index)}
                  onKeyDown={e => keyBlock(e, index)}
                  className={cn('min-w-0', mini && 'flex flex-wrap items-baseline gap-x-2')}
                >
                  <div className="flex items-center gap-1 truncate font-medium">
                    <ChevronRight className="h-4 w-4 shrink-0" aria-hidden />
                    <span className="truncate">{label}</span>
                  </div>
                  <div id={`span-summary-${index}`} className="min-w-0">
                    {summary?.classes && <div className="truncate">{summary.classes}</div>}
                    {!mini && summary?.rules && <div className="truncate text-xs text-muted-foreground">{summary.rules}</div>}
                  </div>
                </div>
              )}
              {!readOnly && !showEditor && !mini && (
                <div
                  role="separator"
                  aria-orientation="horizontal"
                  aria-label={`Change the length of ${label}`}
                  aria-valuenow={span.windowMinutes}
                  aria-valuetext={`${span.windowMinutes} minutes`}
                  aria-valuemin={MIN_SPAN_MINUTES}
                  aria-valuemax={MAX_SPAN_MINUTES}
                  tabIndex={0}
                  draggable={false}
                  onClick={e => e.stopPropagation()}
                  onPointerDown={e => startResize(e, index)}
                  onPointerMove={moveResize}
                  onPointerUp={endResize}
                  onPointerCancel={endResize}
                  onLostPointerCapture={endResize}
                  onKeyDown={e => keyResize(e, index)}
                  className="absolute bottom-0 left-0 h-3 w-full touch-none cursor-row-resize bg-primary/30 hover:bg-primary focus-visible:bg-primary"
                />
              )}
            </div>
          </div>
        );
      })}
    </div>
  );
}
