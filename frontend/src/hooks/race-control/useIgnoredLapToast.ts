import { useEffect, useRef } from 'react';
import { toast } from 'sonner';
import { useStomp } from './useStomp';

/** A crossing ignored as sooner than the car's minimum lap (#1193). */
export interface IgnoredLapDto {
  transponderNumber: string;
  driverName: string | null;
  carNumber: string | null;
  sinceMs: number;
  minimumMs: number;
  atMs: number;
}

const seconds = (ms: number) => `${(ms / 1000).toFixed(1)} s`;

/** Flashes up each ignored crossing sent on `topic` (a race's or practice session's ignored-lap topic). */
export function useIgnoredLapToast(topic: string | null) {
  const { data } = useStomp<IgnoredLapDto>(topic);

  // useStomp hands the last frame back when its topic returns, as on a resumed race: toast each frame once
  const shown = useRef<IgnoredLapDto | null>(null);

  useEffect(() => {
    if (!data || data === shown.current) return;
    shown.current = data;
    const car = data.driverName ?? `Transponder ${data.transponderNumber}`;
    const number = data.carNumber ? `Car ${data.carNumber} ` : '';
    toast.warning(`Lap ignored: ${number}${car}`, {
      description: `${seconds(data.sinceMs)} after the last one (minimum ${seconds(data.minimumMs)})`,
    });
  }, [data]);
}
