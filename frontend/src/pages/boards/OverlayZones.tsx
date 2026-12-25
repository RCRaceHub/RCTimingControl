import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';
import { freeParts, renderWidth, partsInZone, type OverlayComponent, type OverlayFree, type OverlayPlacement, type OverlayZone } from './overlayLayout';

/** The strips of text and logos that span their zone, wherever they are dropped. */
const FULL_WIDTH = new Set<OverlayComponent>(['ticker', 'sponsors']);

/** A zone's parts, stacked from the screen edge inwards; a zone with nothing to show renders nothing. */
function Zone({
  zone,
  placement,
  free,
  blocks,
  className,
}: {
  zone: OverlayZone;
  placement: OverlayPlacement;
  free: OverlayFree;
  blocks: Partial<Record<OverlayComponent, ReactNode>>;
  className?: string;
}) {
  // Free parts are drawn by OverlayZones itself, so they do not take space in a zone
  const parts = partsInZone(placement, zone).filter((part) => blocks[part] && !free[part]);
  return (
    <div
      data-zone={zone}
      className={cn(
        'flex min-w-0',
        !zone.endsWith('strip') && 'gap-4',
        zone.startsWith('bottom') ? 'flex-col-reverse' : 'flex-col',
        className,
      )}
    >
      {parts.map((part) => (
        <div key={part} data-part={part} className={cn(
            'empty:hidden has-[>:empty]:hidden',
            FULL_WIDTH.has(part) && 'w-full',
            // The featured driver card has always sat above the chart and battles, not level with them
            part === 'lowerThird' && zone.startsWith('bottom') && !zone.endsWith('strip') && 'mb-28',
          )}>
          {blocks[part]}
        </div>
      ))}
    </div>
  );
}

/**
 * Lays the overlay's parts out in the zones an official chose (#667): a strip across the top, a strip across the
 * foot, and between them a row of three cells at the top and another at the foot. Parts sharing a zone stack, with
 * the sponsor bar and ticker nearest the edge, so nothing needs a hand-worked offset to clear its neighbours. The
 * page is transparent apart from the parts themselves, and only the parts take up space.
 *
 * Parts in `free` leave their zone and are drawn at their own place on the frame (#671): left and top as a percentage
 * of the frame, and a width when one is set. They are painted in a fixed order so an overlap always has the same
 * part on top.
 *
 * @param placement the zone each part sits in
 * @param free the parts placed by position instead of zone
 * @param blocks what to draw for each part; a part left out (or null) is not shown
 */
export function OverlayZones({
  placement,
  free = {},
  blocks,
}: {
  placement: OverlayPlacement;
  free?: OverlayFree;
  blocks: Partial<Record<OverlayComponent, ReactNode>>;
}) {
  const zone = (name: OverlayZone, className?: string) => (
    <Zone zone={name} placement={placement} free={free} blocks={blocks} className={className} />
  );
  return (
    <div className="fixed inset-0 flex flex-col font-sans">
      {zone('top-strip')}
      <div className="flex min-h-0 flex-1 flex-col justify-between gap-4 p-4">
        <div className="grid grid-cols-[minmax(min-content,1fr)_auto_minmax(min-content,1fr)] items-start gap-4">
          {zone('top-left', 'items-start')}
          {zone('top-center', 'items-center')}
          {zone('top-right', 'items-end')}
        </div>
        <div className="grid grid-cols-[minmax(min-content,1fr)_auto_minmax(min-content,1fr)] items-end gap-4">
          {zone('bottom-left', 'items-start')}
          {zone('bottom-center', 'items-center')}
          {zone('bottom-right', 'items-end')}
        </div>
      </div>
      {zone('bottom-strip')}
      {freeParts(free).filter((part) => blocks[part]).map((part) => {
        const place = free[part]!;
        const { x, y } = place;
        // A strip left without a width fills the rest of the frame instead of shrinking to nothing
        const w = renderWidth(place) ?? (FULL_WIDTH.has(part) ? 100 - x : undefined);
        return (
          <div
            key={part}
            data-part={part}
            data-free="true"
            className={cn('absolute empty:hidden has-[>:empty]:hidden', w !== undefined && '[&>*]:w-full! [&>*]:max-w-none')}
            style={{ left: `${x}%`, top: `${y}%`, ...(w === undefined ? {} : { width: `${w}%` }) }}
          >
            {blocks[part]}
          </div>
        );
      })}
    </div>
  );
}
