// Where each part of the streaming overlay sits on the screen (#667). The overlay is cut into eight zones, and an
// official drops each part into one in the Overlay Designer. Parts that share a zone stack. The choice is saved with
// a theme and written to the overlay's address as `?place=chart:top-right,...`, listing only parts moved from their
// default zone, so an unmoved layout adds nothing to the address.

/** The parts of the overlay that can be placed. */
export const OVERLAY_COMPONENTS = ['tower', 'clock', 'battles', 'chart', 'lowerThird', 'ticker', 'sponsors'] as const;
export type OverlayComponent = (typeof OVERLAY_COMPONENTS)[number];

/** The areas of the screen a part can be dropped into: two full-width strips and, between them, six cells. */
export const OVERLAY_ZONES = [
  'top-strip', 'top-left', 'top-center', 'top-right', 'bottom-left', 'bottom-center', 'bottom-right', 'bottom-strip',
] as const;
export type OverlayZone = (typeof OVERLAY_ZONES)[number];

export type OverlayPlacement = Record<OverlayComponent, OverlayZone>;

/** Where each part sits when nothing is moved: the overlay as it looked before the layout could be changed. */
export const DEFAULT_PLACEMENT: OverlayPlacement = {
  tower: 'top-left',
  clock: 'top-right',
  battles: 'bottom-left',
  chart: 'bottom-right',
  lowerThird: 'bottom-center',
  ticker: 'bottom-strip',
  sponsors: 'bottom-strip',
};

export const COMPONENT_LABELS: Record<OverlayComponent, string> = {
  tower: 'Timing tower',
  clock: 'Race clock',
  battles: 'Battles and fastest laps',
  chart: 'Position chart',
  lowerThird: 'Featured driver',
  ticker: 'Ticker',
  sponsors: 'Sponsor bar',
};

export const ZONE_LABELS: Record<OverlayZone, string> = {
  'top-strip': 'Top strip',
  'top-left': 'Top left',
  'top-center': 'Top centre',
  'top-right': 'Top right',
  'bottom-left': 'Bottom left',
  'bottom-center': 'Bottom centre',
  'bottom-right': 'Bottom right',
  'bottom-strip': 'Bottom strip',
};

/** A copy of the default placement, so a caller can change it without touching the shared one. */
export function defaultPlacement(): OverlayPlacement {
  return { ...DEFAULT_PLACEMENT };
}

function isZone(value: unknown): value is OverlayZone {
  return typeof value === 'string' && (OVERLAY_ZONES as readonly string[]).includes(value);
}

function isComponent(value: unknown): value is OverlayComponent {
  return typeof value === 'string' && (OVERLAY_COMPONENTS as readonly string[]).includes(value);
}

/**
 * A placement from a theme's JSON: each known part takes its zone only when the zone is one we know, and every
 * other part keeps its default, so a theme from an older or newer build still opens.
 */
export function placementFromTheme(raw: unknown): OverlayPlacement {
  const placement = defaultPlacement();
  if (typeof raw !== 'object' || raw === null || Array.isArray(raw)) return placement;
  for (const [component, zone] of Object.entries(raw)) {
    if (isComponent(component) && isZone(zone)) placement[component] = zone;
  }
  return placement;
}

/** The `place` address value for a placement ("" when nothing is moved), such as `chart:top-right,ticker:top-strip`. */
export function placementParam(placement: OverlayPlacement): string {
  return OVERLAY_COMPONENTS.filter((c) => placement[c] !== DEFAULT_PLACEMENT[c])
    .map((c) => `${c}:${placement[c]}`)
    .join(',');
}

/** Reads back what {@link placementParam} writes; anything unrecognised keeps the part's default zone. */
export function parsePlacementParam(value: string | null): OverlayPlacement {
  const placement = defaultPlacement();
  for (const pair of (value ?? '').split(',')) {
    const [component, zone] = pair.split(':');
    if (isComponent(component) && isZone(zone)) placement[component] = zone;
  }
  return placement;
}

/** Whether two placements put every part in the same zone. */
export function samePlacement(a: OverlayPlacement, b: OverlayPlacement): boolean {
  return OVERLAY_COMPONENTS.every((c) => a[c] === b[c]);
}

/**
 * The parts in a zone, in the order they stack from the screen edge inwards: the sponsor bar and ticker hug the
 * foot of the page, with everything else above them. The top zones use the same order from the top of the page down.
 */
export function partsInZone(placement: OverlayPlacement, zone: OverlayZone): OverlayComponent[] {
  const edgeFirst: OverlayComponent[] = ['sponsors', 'ticker', 'battles', 'chart', 'lowerThird', 'clock', 'tower'];
  return edgeFirst.filter((c) => placement[c] === zone);
}

// ---- Free positioning (#671) ----
// A part can leave its zone and sit anywhere on the frame. Its place is the top-left corner as a percentage of the
// frame, and optionally a width as a percentage of the frame's width. The zone the part had is kept in the placement,
// so "Snap" puts it back. Free parts never take space from the zones.

/** Where a free part sits: percent of the frame from the left and top, and an optional width in percent. */
export interface FreePosition {
  x: number;
  y: number;
  w?: number;
}

export type OverlayFree = Partial<Record<OverlayComponent, FreePosition>>;

export const FREE_MIN_WIDTH = 5;
export const FREE_MAX = 100;

/** Painting order of free parts, bottom first, so an overlap always has the same part on top. */
export const FREE_PAINT_ORDER: readonly OverlayComponent[] = ['tower', 'battles', 'chart', 'lowerThird', 'clock', 'ticker', 'sponsors'];

const round1 = (n: number) => Math.round(n * 10) / 10;

/**
 * A position held inside the frame: x and y between 0 and 100 and a width between {@link FREE_MIN_WIDTH} and 100.
 * The width is kept as asked, so moving a part right and back does not shrink it; {@link renderWidth} cuts it to the
 * room left of x when it is drawn. Returns null for anything that is not a usable position.
 */
export function clampFree(raw: unknown): FreePosition | null {
  if (typeof raw !== 'object' || raw === null) return null;
  const { x, y, w } = raw as Record<string, unknown>;
  if (typeof x !== 'number' || typeof y !== 'number' || !Number.isFinite(x) || !Number.isFinite(y)) return null;
  const cx = round1(Math.min(Math.max(x, 0), FREE_MAX));
  const cy = round1(Math.min(Math.max(y, 0), FREE_MAX));
  if (typeof w !== 'number' || !Number.isFinite(w)) return { x: cx, y: cy };
  return { x: cx, y: cy, w: round1(Math.min(Math.max(w, FREE_MIN_WIDTH), FREE_MAX)) };
}

/** The width a free part is drawn at: the width asked for, cut to the room left of x; undefined when the part sizes itself. */
export function renderWidth(position: FreePosition): number | undefined {
  return position.w === undefined ? undefined : Math.min(position.w, Math.max(FREE_MIN_WIDTH, FREE_MAX - position.x));
}

/** Free positions from a theme's JSON; unknown parts and unusable positions are dropped, the rest are clamped. */
export function freeFromTheme(raw: unknown): OverlayFree {
  const free: OverlayFree = {};
  if (typeof raw !== 'object' || raw === null || Array.isArray(raw)) return free;
  for (const [component, position] of Object.entries(raw)) {
    const clamped = isComponent(component) ? clampFree(position) : null;
    if (clamped) free[component as OverlayComponent] = clamped;
  }
  return free;
}

/** The `free` address value, such as `chart:34:24:30,clock:55:33` (width left off when the part sizes itself). */
export function freeParam(free: OverlayFree): string {
  return OVERLAY_COMPONENTS.filter((c) => free[c])
    .map((c) => {
      const p = free[c]!;
      return [c, p.x, p.y, ...(p.w === undefined ? [] : [p.w])].join(':');
    })
    .join(',');
}

/** Reads back what {@link freeParam} writes; malformed pairs are skipped and numbers are clamped. */
export function parseFreeParam(value: string | null): OverlayFree {
  const free: OverlayFree = {};
  for (const pair of (value ?? '').split(',')) {
    const [component, x, y, w] = pair.split(':');
    if (!isComponent(component) || x === undefined || y === undefined || x === '' || y === '') continue;
    const clamped = clampFree({ x: Number(x), y: Number(y), w: w === undefined || w === '' ? undefined : Number(w) });
    if (clamped) free[component] = clamped;
  }
  return free;
}

/** Whether two free layouts are identical. */
export function sameFree(a: OverlayFree, b: OverlayFree): boolean {
  return freeParam(a) === freeParam(b);
}

/** The parts of a layout that are free, in painting order. */
export function freeParts(free: OverlayFree): OverlayComponent[] {
  return FREE_PAINT_ORDER.filter((c) => free[c]);
}

/**
 * Pairs of free parts that may overlap, as a rough check for the designer's warning. A part without a width is taken
 * as 25% wide and 8% tall, as the designer's sketch draws it, which is only an estimate: the real size comes from its content.
 */
export function overlappingFree(free: OverlayFree, off: ReadonlySet<OverlayComponent> = new Set(), sizeOf: (part: OverlayComponent) => { w: number; h: number } = () => ({ w: 25, h: 8 })): [OverlayComponent, OverlayComponent][] {
  const parts = freeParts(free).filter((c) => !off.has(c));
  const rect = (c: OverlayComponent) => {
    const p = free[c]!;
    const s = sizeOf(c);
    return { x: p.x, y: p.y, w: p.w ?? s.w, h: s.h };
  };
  const pairs: [OverlayComponent, OverlayComponent][] = [];
  for (let i = 0; i < parts.length; i++) {
    for (let j = i + 1; j < parts.length; j++) {
      const a = rect(parts[i]);
      const b = rect(parts[j]);
      if (a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h) pairs.push([parts[i], parts[j]]);
    }
  }
  return pairs;
}
