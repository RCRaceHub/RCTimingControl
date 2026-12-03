import { useEffect, useState } from 'react';
import { useStomp } from '@/hooks/race-control/useStomp';
import type { LowerThirdMode } from '@/pages/boards/boardFormat';

/** A frame on the race's featured topic: the server's choice of car, from the director or a battle (#969). */
type FeaturedFrame = { raceId: number; entryId: number; source: 'director' | 'battle'; holdMs: number };

/**
 * The car the overlay's lower third is showing right now (#533), or null. The server chooses the car: the race
 * director's pick, or the leader of a battle for the top places, with the rules for when and how often in
 * {@code FeaturedDriverService}. This only shows what it is sent, for the kinds {@code mode} lets in, and hides it
 * again after the time the frame names.
 */
export function useFeaturedDriver(raceId: number | null, mode: LowerThirdMode): number | null {
  const [shown, setShown] = useState<{ raceId: number; entryId: number; holdMs: number } | null>(null);

  const { data: frame } = useStomp<FeaturedFrame>(raceId && mode !== 'off' ? `/topic/race/${raceId}/featured` : null);
  // State is adjusted while rendering, not in an effect, when a new frame arrives
  const [seenFrame, setSeenFrame] = useState<FeaturedFrame | null>(null);
  if (frame !== seenFrame) {
    setSeenFrame(frame);
    const wanted = frame && (frame.source === 'director'
      ? mode === 'director' || mode === 'both'
      : mode === 'battle' || mode === 'both');
    if (frame && wanted) setShown({ raceId: frame.raceId, entryId: frame.entryId, holdMs: frame.holdMs });
  }

  // A car left over from another race, or from a mode that has since been switched off, is dropped at once
  if (shown && (shown.raceId !== raceId || mode === 'off')) setShown(null);

  useEffect(() => {
    if (!shown) return;
    const timer = setTimeout(() => setShown(null), shown.holdMs);
    return () => clearTimeout(timer);
  }, [shown]);

  return shown && shown.raceId === raceId ? shown.entryId : null;
}
