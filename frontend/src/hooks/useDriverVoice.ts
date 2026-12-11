import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getDriverVoiceDrivers, getNowNext } from '@/lib/boardsApi';
import { subscribeTopic, type StompStatus } from '@/lib/stompConnection';
import type { DriverCue } from '@/lib/driverVoice';
import { publicQueryKeys } from './publicQueryKeys';

/** The meeting racing today, polled, for the Listen page (#1007). */
export function useTodaysMeeting() {
  return useQuery({
    queryKey: publicQueryKeys.boards.nowNext(null),
    queryFn: () => getNowNext(null),
    refetchInterval: 15_000,
  });
}

/** The drivers to pick from at a meeting (#1007). */
export function useDriverVoiceDrivers(eventId: number | null) {
  return useQuery({
    queryKey: publicQueryKeys.boards.driverVoiceDrivers(eventId),
    queryFn: () => getDriverVoiceDrivers(eventId!),
    enabled: eventId !== null,
    staleTime: 60_000,
  });
}

/**
 * Hands every cue the server sends for one of {@code entryIds} to {@code onCue}, for the whole meeting on one
 * subscription, so the phone hears each heat and final its driver is in without re-subscribing. Nothing is
 * subscribed while {@code active} is false. Returns the connection status.
 */
export function useDriverCues(
  eventId: number | null,
  entryIds: number[],
  active: boolean,
  onCue: (cue: DriverCue) => void,
): StompStatus {
  const [status, setStatus] = useState<StompStatus>('disconnected');
  // The latest values are read inside the frame handler, so a change does not drop and re-open the subscription
  const entries = useRef(entryIds);
  const handler = useRef(onCue);
  useEffect(() => {
    entries.current = entryIds;
    handler.current = onCue;
  });

  useEffect(() => {
    if (eventId === null || !active) return;
    return subscribeTopic(`/topic/event/${eventId}/driver-cues`, {
      onFrame: (body) => {
        try {
          const cue = JSON.parse(body) as DriverCue;
          if (cue.type === 'driverCue' && entries.current.includes(cue.entryId)) handler.current(cue);
        } catch {
          // ignore a malformed frame
        }
      },
      onStatus: setStatus,
    });
  }, [eventId, active]);

  return active ? status : 'disconnected';
}

/** What the speech voice can do on this phone. */
export function speechSupported(): boolean {
  return typeof window !== 'undefined' && 'speechSynthesis' in window;
}

/**
 * Speaks {@code text} with the phone's voice. A call being spoken is finished, but calls still waiting behind it are
 * dropped: a late call is worth less than the next lap's, so at most one waits.
 */
export function speak(text: string, volume: number, voiceUri: string): void {
  if (!speechSupported()) return;
  const synth = window.speechSynthesis;
  if (synth.pending) synth.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.volume = volume;
  const voice = voiceUri ? synth.getVoices().find(v => v.voiceURI === voiceUri) : undefined;
  if (voice) utterance.voice = voice;
  synth.speak(utterance);
}

/**
 * Keeps the screen awake while {@code active}, because a locked phone stops the speech and the live connection.
 * Needs HTTPS and a browser with the Screen Wake Lock API; returns whether the lock is held, so the page can say so.
 */
export function useWakeLock(active: boolean): boolean {
  const [held, setHeld] = useState(false);
  useEffect(() => {
    if (!active || !('wakeLock' in navigator)) return;
    let lock: WakeLockSentinel | null = null;
    let cancelled = false;
    const acquire = () => {
      if (lock && !lock.released) return;
      navigator.wakeLock.request('screen').then(sentinel => {
        if (cancelled || (lock && !lock.released)) {
          void sentinel.release();
          return;
        }
        lock = sentinel;
        setHeld(true);
        sentinel.addEventListener('release', () => {
          if (lock === sentinel) setHeld(false);
        });
      }).catch(() => setHeld(false));
    };
    acquire();
    // The browser drops the lock when the tab is hidden; take it again when the driver comes back
    const onVisible = () => {
      if (document.visibilityState === 'visible') acquire();
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', onVisible);
      if (lock) void lock.release();
      setHeld(false);
    };
  }, [active]);
  return held;
}
