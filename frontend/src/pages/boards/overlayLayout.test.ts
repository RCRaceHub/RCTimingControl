import { describe, it, expect } from 'vitest';
import { DEFAULT_OVERLAY_DESIGN, overlayDesignFromTheme, overlayQuery, parseOverlayOptions } from './boardFormat';
import {
  DEFAULT_PLACEMENT, clampFree, defaultPlacement, freeFromTheme, freeParam, renderWidth, overlappingFree, parseFreeParam, parsePlacementParam,
  partsInZone, placementFromTheme, placementParam,
} from './overlayLayout';

describe('overlay placement', () => {
  it('writes nothing for the default layout', () => {
    expect(placementParam(defaultPlacement())).toBe('');
    expect(overlayQuery(DEFAULT_OVERLAY_DESIGN)).toBe('');
  });

  it('writes only the parts that moved, and reads them back', () => {
    const moved = { ...defaultPlacement(), chart: 'top-right' as const, ticker: 'top-strip' as const };
    expect(placementParam(moved)).toBe('chart:top-right,ticker:top-strip');
    const query = overlayQuery({ ...DEFAULT_OVERLAY_DESIGN, placement: moved });
    expect(query).toBe('?place=chart:top-right,ticker:top-strip');
    expect(parseOverlayOptions(new URLSearchParams(query)).placement).toEqual(moved);
  });

  it('ignores unknown parts and zones', () => {
    expect(parsePlacementParam('nope:top-left,chart:middle,tower:top-right')).toEqual({
      ...DEFAULT_PLACEMENT,
      tower: 'top-right',
    });
    expect(parsePlacementParam(null)).toEqual(DEFAULT_PLACEMENT);
  });

  it('takes a theme without a placement as the default layout', () => {
    expect(overlayDesignFromTheme({ theme: 'light' }).placement).toEqual(DEFAULT_PLACEMENT);
    expect(placementFromTheme([1, 2])).toEqual(DEFAULT_PLACEMENT);
    expect(overlayDesignFromTheme({ placement: { chart: 'top-left', ticker: 7 } }).placement).toEqual({
      ...DEFAULT_PLACEMENT,
      chart: 'top-left',
    });
  });

  it('stacks the sponsor bar and ticker nearest the edge', () => {
    expect(partsInZone(DEFAULT_PLACEMENT, 'bottom-strip')).toEqual(['sponsors', 'ticker']);
    expect(partsInZone({ ...DEFAULT_PLACEMENT, tower: 'bottom-left' }, 'bottom-left')).toEqual(['battles', 'tower']);
  });
});

describe('overlay free positions', () => {
  it('writes nothing when no part is free', () => {
    expect(freeParam({})).toBe('');
    expect(overlayQuery(DEFAULT_OVERLAY_DESIGN)).not.toContain('free=');
  });

  it('writes free parts into the address and reads them back', () => {
    const free = { chart: { x: 34, y: 24, w: 30 }, clock: { x: 55, y: 33 } };
    expect(freeParam(free)).toBe('clock:55:33,chart:34:24:30');
    const query = overlayQuery({ ...DEFAULT_OVERLAY_DESIGN, free });
    expect(parseOverlayOptions(new URLSearchParams(query)).free).toEqual(free);
  });

  it('clamps out-of-range values and drops unusable ones', () => {
    expect(clampFree({ x: -5, y: 140, w: 400 })).toEqual({ x: 0, y: 100, w: 100 });
    expect(clampFree({ x: 90, y: 10, w: 50 })).toEqual({ x: 90, y: 10, w: 50 });
    expect(renderWidth({ x: 90, y: 10, w: 50 })).toBe(10);
    expect(renderWidth({ x: 90, y: 10 })).toBeUndefined();
    expect(clampFree({ x: 10, y: 10, w: 1 })).toEqual({ x: 10, y: 10, w: 5 });
    expect(clampFree({ x: 'a', y: 1 })).toBeNull();
    expect(parseFreeParam('chart:1:2:')).toEqual({ chart: { x: 1, y: 2 } });
    expect(parseFreeParam('nope:1:2,chart:x:2,tower:200:-3,ticker:5')).toEqual({ tower: { x: 100, y: 0 } });
    expect(freeFromTheme([1])).toEqual({});
    expect(freeFromTheme({ chart: { x: 1, y: 2 }, bad: { x: 1, y: 1 }, tower: 'x' })).toEqual({ chart: { x: 1, y: 2 } });
  });

  it('takes a theme without free parts as having none', () => {
    expect(overlayDesignFromTheme({ theme: 'light' }).free).toEqual({});
  });

  it('warns about free parts whose boxes cross', () => {
    expect(overlappingFree({ chart: { x: 10, y: 10, w: 30 }, clock: { x: 30, y: 12, w: 20 } })).toEqual([['chart', 'clock']]);
    expect(overlappingFree({ chart: { x: 10, y: 10, w: 20 }, clock: { x: 60, y: 60, w: 20 } })).toEqual([]);
    expect(overlappingFree({ chart: { x: 10, y: 10, w: 30 }, clock: { x: 30, y: 12, w: 20 } }, new Set(['clock' as const]))).toEqual([]);
  });
});
