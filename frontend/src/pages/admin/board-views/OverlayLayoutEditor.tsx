import { useRef, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { Button } from '@/components/ui/button';
import { cn } from '@/lib/utils';
import {
  COMPONENT_LABELS, FREE_MIN_WIDTH, OVERLAY_COMPONENTS, OVERLAY_ZONES, ZONE_LABELS, clampFree, defaultPlacement,
  freeParts, overlappingFree, renderWidth, partsInZone, samePlacement, sameFree,
  type FreePosition, type OverlayComponent, type OverlayFree, type OverlayPlacement, type OverlayZone,
} from '@/pages/boards/overlayLayout';

const DRAG_TYPE = 'application/x-overlay-part';

/** Where each zone sits on the sketch of the screen. */
const ZONE_CLASS: Record<OverlayZone, string> = {
  'top-strip': 'col-span-3',
  'top-left': 'row-start-2 col-start-1',
  'top-center': 'row-start-2 col-start-2',
  'top-right': 'row-start-2 col-start-3',
  'bottom-left': 'row-start-3 col-start-1',
  'bottom-center': 'row-start-3 col-start-2',
  'bottom-right': 'row-start-3 col-start-3',
  'bottom-strip': 'col-span-3',
};

/** Where a part starts when it is first set free, near the zone it was in: x and y in percent of the frame. */
function startingPlace(zone: OverlayZone): FreePosition {
  if (zone === 'top-strip') return { x: 0, y: 0, w: 100 };
  if (zone === 'bottom-strip') return { x: 0, y: 90, w: 100 };
  const x = zone.endsWith('left') ? 2 : zone.endsWith('center') ? 35 : 65;
  return { x, y: zone.startsWith('top') ? 5 : 65 };
}

/** The height the sketch gives a free part, in percent of the frame; the real height comes from its content. */
const SKETCH_HEIGHT = 8;

/**
 * A number box for a percentage that keeps what is being typed and commits it, clamped, on blur or Enter, so a
 * value such as 30 can be typed through 3 without being corrected on the way. Empty commits null.
 */
function PercentBox({
  label, value, min, placeholder, onCommit,
}: {
  label: string;
  value: number | undefined;
  min: number;
  placeholder?: string;
  onCommit: (value: number | null) => void;
}) {
  const [text, setText] = useState<string | null>(null);
  const commit = () => {
    if (text === null) return;
    const n = Number(text);
    onCommit(text.trim() === '' ? null : Number.isFinite(n) ? n : null);
    setText(null);
  };
  return (
    <input
      type="number"
      min={min}
      max={100}
      step={1}
      placeholder={placeholder}
      aria-label={label}
      className="h-7 w-16 rounded border bg-background px-1"
      value={text ?? value ?? ''}
      onChange={(e) => setText(e.target.value)}
      onBlur={commit}
      onKeyDown={(e) => {
        if (e.key === 'Enter') commit();
      }}
    />
  );
}

/**
 * Where the parts of the streaming overlay sit (#667): a sketch of the screen cut into the overlay's zones, with a
 * chip for each part that is dragged from one zone to another. Each part also has a drop-down of zones, for the
 * keyboard and for touch screens. Parts that are switched off stay on the sketch, dimmed, so their place is kept for
 * when they are switched back on.
 *
 * A part can also be set free: it then sits at an x and y (percent of the frame) and an optional width (#671). Free
 * parts are dragged on the sketch (arrow keys nudge by one percent) or typed into number boxes, and a warning shows when
 * two of them may overlap; the one lower in the painting order is covered. "Snap" puts a part back in its zone.
 *
 * @param placement the zone each part is in now (kept for a free part, so Snap can return to it)
 * @param free the parts that are free, with their positions
 * @param onFreeChange called with the new free positions
 * @param off the parts the design has switched off
 * @param onChange called with the new placement after a move or a reset
 */
export function OverlayLayoutEditor({
  placement,
  free,
  off,
  onChange,
  onFreeChange,
}: {
  placement: OverlayPlacement;
  free: OverlayFree;
  onFreeChange: (free: OverlayFree) => void;
  off: ReadonlySet<OverlayComponent>;
  onChange: (placement: OverlayPlacement) => void;
}) {
  const [over, setOver] = useState<OverlayZone | null>(null);
  const frame = useRef<HTMLDivElement>(null);
  const drag = useRef<{ part: OverlayComponent; dx: number; dy: number } | null>(null);
  // Moving a part into a zone also snaps it, so a zone drop always does what it says
  const snap = (part: OverlayComponent) => {
    if (!free[part]) return;
    onFreeChange(Object.fromEntries(Object.entries(free).filter(([key]) => key !== part)));
  };
  const move = (part: OverlayComponent, zone: OverlayZone) => {
    snap(part);
    if (placement[part] !== zone) onChange({ ...placement, [part]: zone });
  };
  const setFree = (part: OverlayComponent, position: Partial<FreePosition> | null) => {
    const base = free[part] ?? startingPlace(placement[part]);
    const next = position === null ? null : clampFree({ ...base, ...position });
    if (next) onFreeChange({ ...free, [part]: next });
  };
  const onPointerDown = (part: OverlayComponent) => (e: PointerEvent<HTMLElement>) => {
    const box = frame.current?.getBoundingClientRect();
    const place = free[part];
    if (!box || !place || e.button !== 0) return;
    e.preventDefault();
    drag.current = {
      part,
      dx: e.clientX - (box.left + (place.x / 100) * box.width),
      dy: e.clientY - (box.top + (place.y / 100) * box.height),
    };
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e: PointerEvent<HTMLElement>) => {
    const box = frame.current?.getBoundingClientRect();
    const d = drag.current;
    if (!box || !d || box.width === 0 || box.height === 0) return;
    const x = ((e.clientX - d.dx - box.left) / box.width) * 100;
    const y = ((e.clientY - d.dy - box.top) / box.height) * 100;
    setFree(d.part, { x: Math.round(x), y: Math.round(y) });
  };
  const endDrag = () => {
    drag.current = null;
  };
  const onKey = (part: OverlayComponent) => (e: KeyboardEvent<HTMLElement>) => {
    const place = free[part];
    const step = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
    if (!place || !step) return;
    e.preventDefault();
    const size = e.shiftKey ? 10 : 1;
    setFree(part, { x: place.x + step[0] * size, y: place.y + step[1] * size });
  };
  const overlaps = overlappingFree(free, off);

  return (
    <div className="space-y-3">
      <div
        ref={frame}
        className="relative aspect-video"
        data-testid="layout-frame"
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => {
          e.preventDefault();
          setOver(null);
          const part = e.dataTransfer.getData(DRAG_TYPE);
          const box = frame.current?.getBoundingClientRect();
          if (!box || box.width === 0 || box.height === 0 || !(OVERLAY_COMPONENTS as readonly string[]).includes(part)) return;
          setFree(part as OverlayComponent, {
            x: Math.round(((e.clientX - box.left) / box.width) * 100),
            y: Math.round(((e.clientY - box.top) / box.height) * 100),
          });
        }}
      >
        <div
          className="grid h-full grid-cols-3 grid-rows-[auto_1fr_1fr_auto] gap-1.5 rounded-md border bg-muted/40 p-1.5"
          data-testid="layout-canvas"
        >
          {OVERLAY_ZONES.map((zone) => (
            <div
              key={zone}
              data-testid={`zone-${zone}`}
              aria-label={ZONE_LABELS[zone]}
              className={cn(
                'flex min-h-14 flex-col gap-1 rounded border border-dashed p-1',
                ZONE_CLASS[zone],
                over === zone && 'border-primary bg-primary/10',
              )}
              onDragOver={(e) => {
                e.preventDefault();
                setOver(zone);
              }}
              onDragLeave={() => setOver((z) => (z === zone ? null : z))}
              onDrop={(e) => {
                setOver(null);
                // Shift held: the drop is "anywhere", so leave it to the frame, which sets the part free here
                if (e.shiftKey) return;
                e.preventDefault();
                // Without this the drop bubbles to the frame, which would set the part free as well
                e.stopPropagation();
                const part = e.dataTransfer.getData(DRAG_TYPE);
                if ((OVERLAY_COMPONENTS as readonly string[]).includes(part)) move(part as OverlayComponent, zone);
              }}
            >
              <span className="text-[10px] uppercase tracking-wide text-muted-foreground">{ZONE_LABELS[zone]}</span>
              {partsInZone(placement, zone).filter((part) => !free[part]).map((part) => (
                <span
                  key={part}
                  draggable
                  data-testid={`chip-${part}`}
                  className={cn(
                    'cursor-grab select-none rounded bg-primary px-2 py-1 text-xs text-primary-foreground',
                    off.has(part) && 'opacity-40',
                  )}
                  onDragStart={(e) => {
                    e.dataTransfer.setData(DRAG_TYPE, part);
                    e.dataTransfer.effectAllowed = 'move';
                  }}
                >
                  {COMPONENT_LABELS[part]}
                  {off.has(part) && ' (off)'}
                </span>
              ))}
            </div>
          ))}
        </div>
        {freeParts(free).map((part) => {
          const { x, y, w } = free[part]!;
          return (
            <span
              key={part}
              tabIndex={0}
              role="button"
              data-testid={`free-${part}`}
              aria-label={`${COMPONENT_LABELS[part]}, free at ${x}, ${y}`}
              className={cn(
                'absolute cursor-move touch-none focus-visible:ring-2 focus-visible:ring-ring select-none overflow-hidden rounded border-2 border-warning bg-warning/80 px-2 py-1 text-xs text-foreground',
                off.has(part) && 'opacity-40',
              )}
              style={{ left: `${x}%`, top: `${y}%`, width: `${renderWidth({ x, y, w }) ?? 25}%`, height: `${SKETCH_HEIGHT}%` }}
              onPointerDown={onPointerDown(part)}
              onPointerMove={onPointerMove}
              onPointerUp={endDrag}
              onPointerCancel={endDrag}
              onKeyDown={onKey(part)}
            >
              {COMPONENT_LABELS[part]}
            </span>
          );
        })}
      </div>
      {overlaps.length > 0 && (
        <p className="text-xs text-warning" role="status">
          May overlap: {overlaps.map(([a, b]) => `${COMPONENT_LABELS[a]} and ${COMPONENT_LABELS[b]}`).join('; ')}.
          The one listed second is drawn on top.
        </p>
      )}
      <div className="space-y-1.5">
        {OVERLAY_COMPONENTS.map((part) => (
          <div key={part} className="space-y-1">
            <div className="flex items-center justify-between gap-2 text-sm">
              {COMPONENT_LABELS[part]}
              <span className="flex items-center gap-1">
                <select
                  aria-label={`${COMPONENT_LABELS[part]} zone`}
                  className="h-8 rounded border bg-background px-2"
                  value={free[part] ? 'free' : placement[part]}
                  onChange={(e) => {
                    if (e.target.value === 'free') setFree(part, {});
                    else move(part, e.target.value as OverlayZone);
                  }}
                >
                  <option value="free">Free</option>
                  {OVERLAY_ZONES.map((zone) => (
                    <option key={zone} value={zone}>{ZONE_LABELS[zone]}</option>
                  ))}
                </select>
                {free[part] && (
                  <Button type="button" variant="outline" size="sm" aria-label={`Snap ${COMPONENT_LABELS[part]} back to its zone`} onClick={() => snap(part)}>Snap</Button>
                )}
              </span>
            </div>
            {free[part] && (
              <div className="flex items-center justify-end gap-2 text-xs">
                {(['x', 'y', 'w'] as const).map((field) => (
                  <label key={field} className="flex items-center gap-1">
                    {field === 'w' ? 'width' : field}
                    <PercentBox
                      label={`${COMPONENT_LABELS[part]} ${field === 'w' ? 'width' : field}`}
                      value={free[part]![field]}
                      min={field === 'w' ? FREE_MIN_WIDTH : 0}
                      placeholder={field === 'w' ? 'auto' : undefined}
                      onCommit={(v) => {
                        if (v === null && field === 'w') {
                          const { x, y } = free[part]!;
                          onFreeChange({ ...free, [part]: { x, y } });
                        } else if (v !== null) setFree(part, { [field]: v });
                      }}
                    />
                    %
                  </label>
                ))}
              </div>
            )}
          </div>
        ))}
      </div>
      <Button
        type="button"
        variant="outline"
        size="sm"
        disabled={samePlacement(placement, defaultPlacement()) && sameFree(free, {})}
        onClick={() => {
          onChange(defaultPlacement());
          onFreeChange({});
        }}
      >
        Reset layout
      </Button>
    </div>
  );
}
