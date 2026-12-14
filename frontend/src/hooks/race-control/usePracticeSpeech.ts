import { useEffect, useRef, useState } from 'react';
import { routeCue } from '@/lib/audioOutput';
import {
  CALL_BURST,
  CALL_BURST_WINDOW_MS,
  clampBusyTrack,
  clampSpeechRate,
  DEFAULT_BUSY_TRACK,
  LAP_CALL_STALE_MS,
  namesForBusyTrack,
  newLapCalls,
  ON_TRACK_WINDOW_MS,
  type BusyTrackPrefs,
} from '@/lib/practiceSpeech';
import type { PracticeTimingRowDto } from '@/lib/practiceApi';

const STORAGE_KEY = 'rc-practice-speech';

export interface PracticeSpeechPrefs {
  /** Say each lap time as it is completed. */
  on: boolean;
  /** Say first names only. */
  firstNames: boolean;
  /** Speed of the calls: 1 is normal, up to 2, in steps of 0.1. */
  rate: number;
  /** Quieter names as the track fills (experiment busyTrack); only used while that switch is on. */
  busy: BusyTrackPrefs;
}

function load(): PracticeSpeechPrefs {
  try {
    const parsed = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') as Partial<PracticeSpeechPrefs>;
    return { on: parsed.on === true, firstNames: parsed.firstNames === true, rate: clampSpeechRate(parsed.rate ?? 1),
      busy: clampBusyTrack(parsed.busy) };
  } catch {
    return { on: false, firstNames: false, rate: 1, busy: DEFAULT_BUSY_TRACK };
  }
}

/**
 * Open practice's spoken lap times (#482): when a driver completes a lap, says their name and the lap time on the
 * outputs the club ticked for "Lap times in open practice". Off until switched on, and kept per browser, since the
 * speakers belong to the machine. The first view of the loaded table is only noted, so laps already run are not
 * read out; a call that has waited more than a few seconds behind others is dropped rather than said late, and a
 * driver with no name is not called; `ready` is false until the session and its table have been fetched, and the noted view is forgotten
 * whenever it is false or the session changes, so a table is never compared with another session's.
 */
export function usePracticeSpeech(sessionId: number, rows: PracticeTimingRowDto[], sessionRunning: boolean,
                                  ready: boolean, busyTrack = false) {
  const [prefs, setPrefs] = useState<PracticeSpeechPrefs>(load);
  const seen = useRef<Map<string, number> | null>(null);
  const seenFor = useRef(sessionId);
  const lastLapAt = useRef<Map<string, number>>(new Map());
  const callTimes = useRef<number[]>([]);

  useEffect(() => {
    if (!ready || seenFor.current !== sessionId) {
      seen.current = null;
      seenFor.current = sessionId;
      lastLapAt.current.clear();
      callTimes.current = [];
      if (!ready) return;
    }
    const before = seen.current;
    seen.current = new Map(rows.map((r) => [r.transponderNumber, r.laps]));
    const now = Date.now();
    for (const r of rows) {
      if (before !== null && r.laps > (before.get(r.transponderNumber) ?? 0)) {
        lastLapAt.current.set(r.transponderNumber, now);
      }
    }
    for (const [number, at] of lastLapAt.current) {
      if (now - at > ON_TRACK_WINDOW_MS) lastLapAt.current.delete(number);
    }
    if (before === null || !prefs.on || !sessionRunning) return;
    // Busy track: how many cars lapped in the last minute, and whether calls are bunching up
    const cars = [...lastLapAt.current.values()].filter((t) => now - t <= ON_TRACK_WINDOW_MS).length;
    callTimes.current = callTimes.current.filter((t) => now - t <= CALL_BURST_WINDOW_MS);
    const base = prefs.firstNames ? 'first' : 'full';
    const names = (backlog: boolean) => (busyTrack ? namesForBusyTrack(cars, prefs.busy, base, backlog) : base);
    // Each call made in this batch counts towards the backlog for the next, so a burst steps down within one poll
    const nameStep = () => {
      const step = names(callTimes.current.length >= CALL_BURST);
      callTimes.current.push(now);
      return step;
    };
    for (const text of newLapCalls(before, rows, nameStep)) {
      routeCue('practiceLaps', 1, { kind: 'speech', text, rate: prefs.rate, staleMs: LAP_CALL_STALE_MS });
    }
  }, [sessionId, rows, ready, prefs.on, prefs.firstNames, prefs.rate, prefs.busy, busyTrack, sessionRunning]);

  function update(next: Partial<PracticeSpeechPrefs>) {
    const merged = {
      ...prefs, ...next, rate: clampSpeechRate(next.rate ?? prefs.rate),
      busy: clampBusyTrack(next.busy ?? prefs.busy),
    };
    setPrefs(merged);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(merged));
    } catch {
      // Storage can be refused (private windows): the choice then lasts until the page reloads
    }
  }

  return { prefs, update };
}
