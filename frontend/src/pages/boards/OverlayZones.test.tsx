import { describe, it, expect } from 'vitest';
import { render } from '@testing-library/react';
import { OverlayZones } from './OverlayZones';
import { DEFAULT_PLACEMENT } from './overlayLayout';

describe('OverlayZones', () => {
  it('puts each part in its zone, with a shared zone stacked edge first', () => {
    const { container } = render(
      <OverlayZones
        placement={{ ...DEFAULT_PLACEMENT, chart: 'top-right' }}
        blocks={{
          tower: <p>tower</p>,
          chart: <p>chart</p>,
          ticker: <p>ticker</p>,
          sponsors: <p>sponsors</p>,
          battles: null,
        }}
      />,
    );
    const parts = (zone: string) =>
      Array.from(container.querySelectorAll(`[data-zone="${zone}"] [data-part]`)).map((e) => e.getAttribute('data-part'));
    expect(parts('top-left')).toEqual(['tower']);
    expect(parts('top-right')).toEqual(['chart']);
    expect(parts('bottom-strip')).toEqual(['sponsors', 'ticker']);
    expect(parts('bottom-left')).toEqual([]);
    // A part with nothing to draw gets no wrapper, so it leaves no gap
    expect(container.querySelector('[data-part="battles"]')).toBeNull();
  });

  it('draws a free part at its own place, outside every zone, with the later part on top', () => {
    const { container } = render(
      <OverlayZones
        placement={DEFAULT_PLACEMENT}
        free={{ chart: { x: 34, y: 24, w: 30 }, clock: { x: 55, y: 33 } }}
        blocks={{ tower: <p>tower</p>, chart: <p>chart</p>, clock: <p>clock</p> }}
      />,
    );
    expect(container.querySelector('[data-zone] [data-part="chart"]')).toBeNull();
    const free = Array.from(container.querySelectorAll<HTMLElement>('[data-free]'));
    expect(free.map((e) => e.getAttribute('data-part'))).toEqual(['chart', 'clock']);
    expect(free[0].style.left).toBe('34%');
    expect(free[0].style.top).toBe('24%');
    expect(free[0].style.width).toBe('30%');
    expect(free[1].style.width).toBe('');
    expect(container.querySelector('[data-zone="top-left"] [data-part="tower"]')).not.toBeNull();
  });
});
