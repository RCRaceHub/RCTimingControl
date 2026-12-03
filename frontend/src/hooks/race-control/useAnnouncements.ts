import { useCallback, useEffect, useRef, useState } from 'react';
import { subscribeTopic } from '@/lib/stompConnection';
import { fillWording, tuningOf, wordingOf, type AudioSettingsDto } from '@/lib/audioApi';
import { finishHornMs, startHornMs, type LapPace } from '@/lib/sounds';
import { routeCue } from '@/lib/audioOutput';
import type { SoundRoute } from '@/lib/audioRouting';

/** Which horn a cue sounds or waits for. */
type HornName = 'start' | 'finish' | 'tick' | 'tickLast';

/**
 * A "say or play this now" instruction from the server (#968). The server decides what is said and when; this page
 * only plays it, on the outputs the club chose for {@code route}.
 */
export interface AnnouncerCue {
  type: 'cue';
  id: string;
  /** When the server sent it, in UTC milliseconds. */
  at: number;
  kind: string;
  text: string | null;
  /** The pre-made clip to play in place of speaking {@code text}. */
  clipKey: string | null;
  route: SoundRoute;
  /** A horn to sound first. */
  horn: HornName | null;
  /** The horn whose length to wait before speaking. */
  afterHorn: 'start' | 'finish' | null;
}

type AudioEvent =
  | { type: 'running-order'; positions: string[] }
  /** Auto run (#338): the time to the next race, or that it is holding for the finals. */
  | { type: 'next-race-warning' | 'auto-run-held'; text: string }
  /** Auto run is about to start the race: the lead-in count. */
  | { type: 'start-countdown'; seconds: number }
  | AnnouncerCue;

/** The most calls "Recent calls" keeps. */
export const RECENT_CALLS_KEPT = 20;

/** A call the page has played, for the Audio panel's "Recent calls" list. */
export interface RecentCall {
  id: string;
  at: number;
  kind: string;
  /** What was said, or a name for a horn alone. */
  text: string;
}

/** A horn alone has no words: the list names it. */
const HORN_LABELS: Record<HornName, string> = {
  start: 'Start horn',
  finish: 'Finish horn',
  tick: 'Beep',
  tickLast: 'Last beep',
};

interface UseAnnouncementsOptions {
  raceId: number | null;
  settings: AudioSettingsDto | null;
  volume?: number;
  /** Called when auto run sends the start lead-in, with the seconds left before the race starts. */
  onStartCountdown?: (seconds: number) => void;
}

/**
 * Plays the race's audio (AUDIO-02 to AUDIO-06, AUDIO-11): subscribes to the race audio STOMP topic and plays each cue
 * the server sends, the grid call, horns, stagger calls, countdown, stop and resume, finish, car finishes and the next
 * race included. Also plays the per-lap beep, which is a local sound, and keeps the last calls for the Audio panel.
 */
export function useAnnouncements({ raceId, settings, volume = 0.8, onStartCountdown }: UseAnnouncementsOptions) {
  // Refs so closures inside timeouts always read latest values without stale captures
  const volumeRef = useRef(volume);
  useEffect(() => { volumeRef.current = volume; }, [volume]);

  const settingsRef = useRef(settings);
  useEffect(() => { settingsRef.current = settings; }, [settings]);

  // Clip URL cache — populated externally via setClipMap (AUDIO-10)
  const clipMapRef = useRef<Record<string, string>>({});

  const onStartCountdownRef = useRef(onStartCountdown);
  useEffect(() => { onStartCountdownRef.current = onStartCountdown; }, [onStartCountdown]);

  const [recent, setRecent] = useState<{ raceId: number | null; calls: RecentCall[] }>({ raceId: null, calls: [] });
  const recentCalls = recent.raceId === raceId ? recent.calls : [];

  // Web Speech API fallback (AUDIO-11), on the outputs the club chose for this kind of line (#478)
  const fallbackSpeak = useCallback((text: string, route: SoundRoute = 'raceCalls') => {
    routeCue(route, volumeRef.current, { kind: 'speech', text });
  }, []);

  // playClip: play a pre-generated clip URL; fall back to the spoken text (AUDIO-10, AUDIO-11)
  const playClip = useCallback((key: string, fallbackText: string, route: SoundRoute = 'raceCalls') => {
    routeCue(route, volumeRef.current, { kind: 'clip', url: clipMapRef.current[key] ?? null, text: fallbackText });
  }, []);

  // setClipMap: populate the clip cache from outside (called by usePregeneratedClips)
  const setClipMap = useCallback((map: Record<string, string>) => {
    clipMapRef.current = map;
  }, []);

  // A different race has different clips: drop the previous race's URLs straight away
  useEffect(() => {
    clipMapRef.current = {};
  }, [raceId]);

  // Every frame is handled as it arrives: two cues sent together must both play
  useEffect(() => {
    if (!raceId) return;
    const timers: ReturnType<typeof setTimeout>[] = [];
    const playCue = (cue: AnnouncerCue) => {
      const sounds = settingsRef.current?.hornSounds;
      let waitMs = 0;
      if (cue.horn) {
        routeCue(cue.route, volumeRef.current, { kind: 'horn', horn: cue.horn, sounds });
      }
      if (cue.afterHorn === 'start') waitMs = startHornMs(sounds);
      else if (cue.afterHorn === 'finish') waitMs = finishHornMs(sounds);
      if (cue.text) {
        const say = () => {
          if (cue.clipKey) playClip(cue.clipKey, cue.text ?? '', cue.route);
          else fallbackSpeak(cue.text ?? '', cue.route);
        };
        if (waitMs > 0) timers.push(setTimeout(say, waitMs));
        else say();
      }
      const call: RecentCall = {
        id: cue.id,
        at: cue.at,
        kind: cue.kind,
        text: cue.text ?? (cue.horn ? HORN_LABELS[cue.horn] : cue.kind),
      };
      setRecent((prev) => ({
        raceId,
        calls: [call, ...(prev.raceId === raceId ? prev.calls : [])].slice(0, RECENT_CALLS_KEPT),
      }));
    };

    const stop = subscribeTopic(`/topic/race/${raceId}/audio`, {
      onStatus: () => undefined,
      onFrame: (body) => {
        let event: AudioEvent;
        try {
          event = JSON.parse(body) as AudioEvent;
        } catch {
          return; // ignore malformed frame
        }
        const s = settingsRef.current;
        if (event.type === 'cue') {
          playCue(event);
        } else if (event.type === 'start-countdown') {
          onStartCountdownRef.current?.(event.seconds);
        } else if (event.type === 'next-race-warning' || event.type === 'auto-run-held') {
          // Auto run's cues (#338): the time to the next race, and the hold for the finals
          if (s?.announceNextRace !== false) fallbackSpeak(event.text, 'nextRace');
        } else if (event.type === 'running-order' && s?.announceRunningOrder && event.positions?.length > 0) {
          const positions = event.positions.map((name, i) => `${i + 1}, ${name}`).join('. ');
          fallbackSpeak(fillWording(wordingOf(s, 'runningOrder'), { positions }), 'runningOrder');
        }
      },
    });
    return () => {
      stop();
      timers.forEach(clearTimeout);
    };
  }, [raceId, playClip, fallbackSpeak]);

  // Per-lap beeps (AUDIO-04): by pace, or one plain beep when the club switches pace beeps off
  const playBeep = useCallback(
    (pace: LapPace) => {
      if (settingsRef.current && !settingsRef.current.announceLapBeep) return;
      const tuning = tuningOf(settingsRef.current);
      // Pace beeps off: every lap gets the plain beep, with no prediction of better or worse
      const plain = settingsRef.current?.paceBeeps === false;
      routeCue('lapBeep', volumeRef.current, {
        kind: 'lapBeep',
        pace: plain ? 'onPace' : pace,
        tone: { hz: tuning.lapBeepHz, ms: tuning.lapBeepMs },
        sounds: settingsRef.current?.hornSounds,
      });
    },
    [],
  );

  return { playBeep, playClip, fallbackSpeak, setClipMap, recentCalls };
}
