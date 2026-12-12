import { adminApi } from '@/lib/adminApi';
import { readOutputDevice } from '@/lib/audioDevice';
import {
  LOCAL_OUTPUT_ID,
  loadRouting,
  outputsFor,
  panValue,
  type OutputPan,
  type SoundRoute,
} from '@/lib/audioRouting';
import { browserVoiceBusy, cancelBrowserSpeech, speakWithBrowser } from '@/lib/speech';
import {
  AnnouncerQueue,
  type ActiveCall,
  type Importance,
} from '@/lib/announcerQueue';
import {
  finishHornMs,
  playElement,
  playFinishHorn,
  playLapBeep,
  playStartHorn,
  playTick,
  setOutputTarget,
  startHornMs,
  type BeepTone,
  type HornSounds,
  type LapPace,
} from '@/lib/sounds';

/**
 * Sends each sound to the outputs the club ticked for it (#478). The tab that works out a sound (race control)
 * plays it itself when the race control output is ticked, and passes it to every other tab of the same browser
 * over a BroadcastChannel; an audio output page that is open for a ticked output plays it on its own sound card
 * and side. Nothing here touches the server, except an output page asking the club's Piper voice to make a
 * spoken line.
 */

/** One sound to play, in a form that can be passed between tabs. */
export type Cue =
  | { kind: 'horn'; horn: 'start' | 'finish' | 'tick' | 'tickLast'; sounds?: HornSounds | null }
  | { kind: 'lapBeep'; pace: LapPace; tone?: BeepTone; sounds?: HornSounds | null }
  /**
   * A line to say. {@code rate} is the speed (1 is normal); {@code staleMs} makes the line optional: it is dropped
   * if it has waited longer than that for the lines before it, or the browser's voice is already busy.
   */
  | { kind: 'speech'; text: string; rate?: number; staleMs?: number; importance?: Importance }
  /** A clip the server made, or the text to say when it can't be played. */
  | { kind: 'clip'; url: string | null; text: string; importance?: Importance; rate?: number };

/** A cue for the output pages named in {@code outputs}. */
interface Envelope {
  outputs: string[];
  volume: number;
  cue: Cue;
}

/** Sent by an output page every few seconds so race control knows it is open. */
interface Presence {
  presence: string;
}

/** Sent to the other tabs of this browser to stop every spoken line at once. */
interface SilenceMessage {
  silence: true;
}

const CHANNEL = 'rc-audio-cues';
/** How often an output page says it is open. */
const PRESENCE_EVERY_MS = 2000;
/** An output page not heard from for this long is taken to be closed. */
const PRESENCE_LIFETIME_MS = 6000;
/** The most the server's speech preview takes in one request. */
const MAX_SPEECH_CHARS = 100;

let opened: BroadcastChannel | null | undefined;
const lastSeen = new Map<string, number>();
const presenceListeners = new Set<() => void>();

/** The output this tab is: race control unless the tab is an audio output page. */
let thisOutput = LOCAL_OUTPUT_ID;
/** The sound card and side last handed to the audio engine. */
let lastDevice: string | null = null;
let lastPan = NaN;
/** Whether the audio engine has ever been given a target, so a later return to the default must be sent too. */
let targetSet = false;
/** The side to use instead of this tab's own while it stands in for an output page that is not open. */
let standInPan: OutputPan | null = null;

/** The channel to the other tabs of this browser, opened on first use; null where the browser has none. */
function getChannel(): BroadcastChannel | null {
  if (opened === undefined) {
    opened = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel(CHANNEL) : null;
    opened?.addEventListener('message', (event: MessageEvent<Presence | SilenceMessage>) => {
      if ((event.data as SilenceMessage | undefined)?.silence === true) {
        silenceSpeech(false);
        return;
      }
      const id = (event.data as Presence | undefined)?.presence;
      if (typeof id !== 'string') return;
      lastSeen.set(id, Date.now());
      presenceListeners.forEach((listener) => listener());
    });
  }
  return opened;
}

/** Whether an output page for this output has said it is open lately. */
export function isOutputOpen(outputId: string): boolean {
  if (outputId === thisOutput) return true;
  const seen = lastSeen.get(outputId);
  return seen !== undefined && Date.now() - seen < PRESENCE_LIFETIME_MS;
}

/** Forgets which output pages were open, for tests. */
export function resetPresence() {
  lastSeen.clear();
}

/** Calls the listener when an output page says it is open; returns the way to stop. */
export function subscribePresence(listener: () => void): () => void {
  getChannel();
  presenceListeners.add(listener);
  return () => {
    presenceListeners.delete(listener);
  };
}

/** Makes this tab the given output and tells the other tabs it is open, until the returned function is called. */
export function setThisOutput(id: string): () => void {
  thisOutput = id;
  lastPan = NaN;
  lastDevice = null;
  if (id === LOCAL_OUTPUT_ID) return () => undefined;
  const announce = () => getChannel()?.postMessage({ presence: id } satisfies Presence);
  announce();
  const timer = setInterval(announce, PRESENCE_EVERY_MS);
  return () => clearInterval(timer);
}

/**
 * Hands the audio engine the sound card kept for this tab's output and the side the club gave it. Run before every
 * sound, so a sound card chosen on any screen of this browser applies at once, to the next sound whatever played it.
 */
export function applyOutputTarget() {
  const deviceId = readOutputDevice(thisOutput)?.deviceId ?? null;
  const def = loadRouting().outputs.find((o) => o.id === thisOutput);
  const pan = panValue(standInPan ?? def?.pan ?? 'both');
  if (pan === lastPan && deviceId === lastDevice) return;
  lastPan = pan;
  lastDevice = deviceId;
  // Nothing to set on a tab that has never been panned or given a sound card
  if (!targetSet && pan === 0 && !deviceId) return;
  targetSet = true;
  setOutputTarget({ deviceId, pan });
}

/** Splits a line at sentence ends, then commas, then spaces, into pieces the speech preview will take. */
export function speechPieces(text: string, max = MAX_SPEECH_CHARS): string[] {
  const pieces: string[] = [];
  let rest = text.trim();
  while (rest.length > max) {
    const window = rest.slice(0, max);
    const cut = Math.max(window.lastIndexOf('. '), window.lastIndexOf(', '), window.lastIndexOf(' '));
    const at = cut > 0 ? cut + 1 : max;
    pieces.push(rest.slice(0, at).trim());
    rest = rest.slice(at).trim();
  }
  if (rest) pieces.push(rest);
  return pieces;
}

/** Spoken lines wait for the one before, as the browser's own voice does. */
let speaking: Promise<void> = Promise.resolve();
/** Bumped by {@link silenceSpeech}: a line queued under an older number is dropped when its turn comes. */
let speechGeneration = 0;
/** The Piper clip playing now, so silence can stop it. */
let playingPiper: HTMLAudioElement | null = null;

/**
 * Stops what is being said on this tab and drops every line waiting, so the next call starts clean. Race control's
 * Silence button uses it; unless {@code tellOtherTabs} is false it also reaches the other tabs of this browser
 * (audio output pages), which each stop their own speech. Horns and beeps are short and are not cut.
 */
export function silenceSpeech(tellOtherTabs = true) {
  announcerQueue.clear();
  speechGeneration += 1;
  const audio = playingPiper;
  playingPiper = null;
  if (audio) {
    audio.pause();
    // A play() still waiting on the sound card change must not start the clip afterwards
    audio.removeAttribute('src');
    audio.load();
    audio.dispatchEvent(new Event('ended'));
  }
  cancelBrowserSpeech();
  if (tellOtherTabs) getChannel()?.postMessage({ silence: true } satisfies SilenceMessage);
}

/** Plays one piece with the club's Piper voice at {@code rate} and resolves when it has ended (or could not play). */
async function playPiper(text: string, volume: number, rate: number): Promise<void> {
  const generation = speechGeneration;
  const wav = await adminApi.competitors.previewSpeech(text);
  // Silence was pressed while Piper was making this line: it must not be heard afterwards
  if (generation !== speechGeneration) return;
  const objectUrl = URL.createObjectURL(wav);
  await new Promise<void>((resolve, reject) => {
    const audio = new Audio(objectUrl);
    audio.playbackRate = rate;
    audio.addEventListener('ended', () => resolve());
    playingPiper = audio;
    playElement(audio, volume, reject);
  }).finally(() => {
    playingPiper = null;
    URL.revokeObjectURL(objectUrl);
  });
}

// ── The announcer queue (experiment announcerQueue) ─────────────────────────────────────────────────────────

/** Whether spoken calls go through {@link AnnouncerQueue}; set from the experiment switch by each audio page. */
let queueEnabled = false;
const announcerQueue = new AnnouncerQueue();
/** How long a low importance call may wait before it is dropped, when the cue sets no limit of its own. */
const LOW_STALE_MS = 8000;
/** How long a tick or a beep ducks speech for, when its own length is not known. */
const SHORT_SOUND_MS = 300;

/** Turns the announcer queue on or off for this tab. */
export function setAnnouncerQueueEnabled(on: boolean) {
  queueEnabled = on;
}

const HIGH_SOUNDS: SoundRoute[] = ['startHorn', 'finishHorn', 'tick', 'startLeadIn', 'raceCalls', 'stagger',
  'countdown', 'raceFinished'];
const MEDIUM_SOUNDS: SoundRoute[] = ['nextRace', 'runningOrder'];

/** How much a call matters, from the sound it is routed as: race control's calls are high, the rest follow. */
export function importanceOf(sound: SoundRoute): Importance {
  if (HIGH_SOUNDS.includes(sound)) return 'high';
  return MEDIUM_SOUNDS.includes(sound) ? 'medium' : 'low';
}

/** Fades an audio element out over {@code ms}, then ends it as if it had finished, so whoever waits on it moves on. */
function fadeAndStop(audio: HTMLAudioElement | null, ms: number, finish: () => void) {
  if (!audio) {
    finish();
    return;
  }
  const from = audio.volume;
  const steps = Math.max(1, Math.round(ms / 15));
  let step = 0;
  const timer = setInterval(() => {
    step += 1;
    audio.volume = Math.max(0, from * (1 - step / steps));
    if (step >= steps) {
      clearInterval(timer);
      audio.pause();
      audio.removeAttribute('src');
      audio.load();
      audio.dispatchEvent(new Event('ended'));
      finish();
    }
  }, 15);
}

/** The time an audio element has left, in milliseconds, or null while its length is not known. */
function audioLeftMs(audio: HTMLAudioElement | null): number | null {
  if (!audio || !Number.isFinite(audio.duration) || audio.duration <= 0) return null;
  return Math.max(0, ((audio.duration - audio.currentTime) * 1000) / (audio.playbackRate || 1));
}

type OutputSide = { deviceId: string | null; pan: number };

/** Plays a pre-made clip as one call of the queue; a clip that cannot play is said as text instead. */
function startClipCall(url: string, volume: number, rate: number, side: OutputSide, onFail: () => void): ActiveCall {
  const audio = new Audio(url);
  audio.playbackRate = rate;
  let finish: () => void = () => undefined;
  const done = new Promise<void>((resolve) => {
    finish = resolve;
  });
  audio.addEventListener('ended', () => finish());
  setOutputTarget(side);
  playElement(audio, volume, () => {
    finish();
    onFail();
  });
  return {
    done,
    remainingMs: () => audioLeftMs(audio),
    duck: (level) => {
      audio.volume = Math.min(1, Math.max(0, volume * level));
    },
    stop: (ms) => fadeAndStop(audio, ms, finish),
  };
}

/**
 * Says text as one call of the queue: with Piper, one piece after another, where this tab is routed to a sound
 * card or side, otherwise with the browser's own voice. A piece Piper cannot make is said by the browser's voice.
 */
function startSpeechCall(text: string, volume: number, rate: number, routed: boolean, side: OutputSide): ActiveCall {
  let finish: () => void = () => undefined;
  const done = new Promise<void>((resolve) => {
    finish = resolve;
  });
  if (!routed) {
    speakWithBrowser(text, volume, rate, finish);
    return {
      done,
      remainingMs: () => null,
      stop: () => {
        cancelBrowserSpeech();
        finish();
      },
    };
  }
  const pieces = speechPieces(text);
  let cancelled = false;
  let current: HTMLAudioElement | null = null;
  let index = 0;
  let level = 1;
  void (async () => {
    try {
      for (; index < pieces.length && !cancelled; index++) {
        const wav = await adminApi.competitors.previewSpeech(pieces[index]);
        if (cancelled) break;
        const objectUrl = URL.createObjectURL(wav);
        try {
          await new Promise<void>((resolve, reject) => {
            const audio = new Audio(objectUrl);
            audio.playbackRate = rate;
            audio.addEventListener('ended', () => resolve());
            current = audio;
            setOutputTarget(side);
            playElement(audio, volume * level, reject);
          });
        } finally {
          current = null;
          URL.revokeObjectURL(objectUrl);
        }
      }
    } catch {
      // Piper could not make or play a piece: the browser's voice says the whole line, and the call ends with it
      if (!cancelled) {
        speakWithBrowser(text, volume, rate, finish);
        return;
      }
    }
    finish();
  })();
  return {
    done,
    // Only the last piece has a known end; before that a cut-in simply fades the call
    remainingMs: () => (index === pieces.length - 1 ? audioLeftMs(current) : null),
    duck: (to) => {
      level = to;
      const playing: HTMLAudioElement | null = current;
      if (playing) playing.volume = Math.min(1, Math.max(0, volume * level));
    },
    stop: (ms) => {
      cancelled = true;
      // Settle now, so a cut-in does not wait for a Piper request that is still being answered
      fadeAndStop(current, ms, finish);
    },
  };
}

/** Puts a spoken line or a clip in the announcer queue, with the importance it was routed with. */
function enqueueCue(cue: Extract<Cue, { kind: 'speech' | 'clip' }>, volume: number) {
  const importance = cue.importance ?? 'low';
  const routed = thisOutput !== LOCAL_OUTPUT_ID || lastDevice !== null || lastPan !== 0;
  // The call starts later, after other sounds may have changed the target: put this one's side back first
  const side: OutputSide = { deviceId: lastDevice, pan: lastPan };
  const staleMs = cue.kind === 'speech' && cue.staleMs !== undefined ? cue.staleMs
    : importance === 'low' ? LOW_STALE_MS : undefined;
  const rate = cue.rate ?? 1;
  announcerQueue.enqueue({
    importance,
    staleMs,
    start: () => {
      if (cue.kind === 'clip' && cue.url) {
        return startClipCall(cue.url, volume, cue.rate ?? 1, side, () => enqueueCue({ kind: 'speech', text: cue.text, importance, rate: cue.rate },
          volume));
      }
      return startSpeechCall(cue.text, volume, rate, routed, side);
    },
  });
}

/**
 * Says text on this tab, one line after another. The browser's own voice always comes out of the default sound
 * card and cannot be panned, so it is used only where nothing is chosen for this tab; otherwise the club's Piper
 * voice is played as audio the tab can route. A line Piper cannot make plays with the browser's voice. A line with
 * {@code staleMs} that has waited longer than that is dropped, and one that was queued before the last
 * {@link silenceSpeech} is never said.
 */
function speakHere(text: string, volume: number, rate = 1, staleMs?: number) {
  const routed = thisOutput !== LOCAL_OUTPUT_ID || lastDevice !== null || lastPan !== 0;
  if (!routed) {
    // The browser queues its own lines: an optional one is dropped when the voice is already busy
    if (staleMs !== undefined && browserVoiceBusy()) return;
    speakWithBrowser(text, volume, rate);
    return;
  }
  // The line plays later, after other sounds may have changed the target: put this one's side back first
  const side = { deviceId: lastDevice, pan: lastPan };
  const generation = speechGeneration;
  const queuedAt = Date.now();
  speaking = speaking.then(async () => {
    if (generation !== speechGeneration) return;
    if (staleMs !== undefined && Date.now() - queuedAt > staleMs) return;
    try {
      for (const piece of speechPieces(text)) {
        if (generation !== speechGeneration) return;
        setOutputTarget(side);
        await playPiper(piece, volume, rate);
      }
    } catch {
      if (generation === speechGeneration) speakWithBrowser(text, volume, rate);
    }
  });
}

/** Says a line on this tab's output, for a test button or a preview; the same route a race call takes. */
export function speakPreview(text: string, volume: number) {
  applyOutputTarget();
  speakHere(text, volume);
}

/**
 * Plays an audio element on this tab's output, for a preview that is not a race sound. {@code onFail} runs if it
 * cannot play.
 */
export function playPreview(audio: HTMLAudioElement, volume: number, onFail: (e?: unknown) => void) {
  applyOutputTarget();
  playElement(audio, volume, onFail);
}

// ── Speed per call (experiment voiceGrid) ─────────────────────────────────────────────────────────────────

/** The club's speeds: the master and each call's own, by the sound the call is routed as; null for normal speed. */
let voiceSpeeds: { master: number; speeds: Record<string, number> } | null = null;
/** The fastest a call is played, however the master and the call's own speed multiply. */
const MAX_SPEECH_RATE = 2.5;

/** Sets the speeds race control's calls play at, or null to play them at normal speed. */
export function setVoiceSpeeds(speeds: { master: number; speeds: Record<string, number> } | null) {
  voiceSpeeds = speeds;
}

/** The speed for a call routed as {@code sound}, or undefined when no speed is set (normal). */
function speedFor(sound: SoundRoute): number | undefined {
  if (!voiceSpeeds) return undefined;
  const rate = voiceSpeeds.master * (voiceSpeeds.speeds[sound] ?? 1);
  return rate === 1 ? undefined : Math.min(MAX_SPEECH_RATE, Math.max(1, Math.round(rate * 100) / 100));
}

/** Plays a cue on this tab. Returns how long a horn plays, in milliseconds, 0 for anything else. */
export function playCueHere(cue: Cue, volume: number): number {
  applyOutputTarget();
  switch (cue.kind) {
    case 'horn':
      if (cue.horn === 'start') {
        if (queueEnabled) announcerQueue.duck(startHornMs(cue.sounds));
        return playStartHorn(volume, cue.sounds);
      }
      if (cue.horn === 'finish') {
        if (queueEnabled) announcerQueue.duck(finishHornMs(cue.sounds));
        return playFinishHorn(volume, cue.sounds);
      }
      if (queueEnabled) announcerQueue.duck(SHORT_SOUND_MS);
      playTick(volume, cue.horn === 'tickLast', cue.sounds);
      return 0;
    case 'lapBeep':
      if (queueEnabled) announcerQueue.duck((cue.tone?.ms ?? SHORT_SOUND_MS) + 100);
      playLapBeep(volume, cue.pace, cue.tone, cue.sounds);
      return 0;
    case 'speech':
      if (queueEnabled) enqueueCue(cue, volume);
      else speakHere(cue.text, volume, cue.rate, cue.staleMs);
      return 0;
    case 'clip':
      if (queueEnabled) {
        enqueueCue(cue, volume);
        return 0;
      }
      if (cue.url) {
        const audio = new Audio(cue.url);
        audio.playbackRate = cue.rate ?? 1;
        playElement(audio, volume, () => speakHere(cue.text, volume, cue.rate));
      } else speakHere(cue.text, volume, cue.rate);
      return 0;
    default:
      return 0;
  }
}

/** How long a horn cue plays, for a spoken line that follows it. */
function hornLength(cue: Cue): number {
  if (cue.kind !== 'horn') return 0;
  if (cue.horn === 'start') return startHornMs(cue.sounds);
  return cue.horn === 'finish' ? finishHornMs(cue.sounds) : 0;
}

/**
 * Plays the cue on every output the club ticked for this sound: here if race control is one of them, and on the
 * output pages for the rest. An output page that has not been heard from lately is taken to be closed, so its
 * share plays here instead of being lost. Returns how long a horn plays so a spoken line can follow it, 0 when
 * the sound plays nowhere.
 */
export function routeCue(sound: SoundRoute, volume: number, sent: Cue): number {
  // A spoken line or clip carries how much it matters, worked out from the sound it is routed as
  const cue: Cue = sent.kind === 'speech' || sent.kind === 'clip'
    ? { ...sent, importance: sent.importance ?? importanceOf(sound), rate: sent.rate ?? speedFor(sound) } : sent;
  const routing = loadRouting();
  const outputs = outputsFor(routing, sound);
  getChannel();
  const open = outputs.filter((id) => id !== thisOutput && isOutputOpen(id));
  const missing = outputs.filter((id) => id !== thisOutput && !open.includes(id));
  if (open.length > 0) getChannel()?.postMessage({ outputs: open, volume, cue } satisfies Envelope);
  if (outputs.includes(thisOutput) || missing.length > 0) {
    // Standing in only for an output page that is not open: keep that output's side, not race control's own
    const sides = new Set(
      outputs.includes(thisOutput) ? [] : missing.map((id) => routing.outputs.find((o) => o.id === id)?.pan ?? 'both'),
    );
    // Outputs on different sides: both speakers, so no side is left out
    standInPan = sides.size === 0 ? null : sides.size === 1 ? [...sides][0] : 'both';
    try {
      return playCueHere(cue, volume) || hornLength(cue);
    } finally {
      standInPan = null;
    }
  }
  return open.length > 0 ? hornLength(cue) : 0;
}

/** Sends a cue to one named output, for the test buttons on the routing grid. */
export function sendCueTo(outputId: string, volume: number, cue: Cue) {
  if (outputId === thisOutput) playCueHere(cue, volume);
  else getChannel()?.postMessage({ outputs: [outputId], volume, cue } satisfies Envelope);
}

const CUE_KINDS = ['horn', 'lapBeep', 'speech', 'clip'];

/** Calls the listener for each cue meant for this tab's output; returns the way to stop. Used by an output page. */
export function listenForCues(onCue: (cue: Cue, volume: number) => void): () => void {
  const channel = getChannel();
  if (!channel) return () => undefined;
  const handler = (event: MessageEvent<Envelope>) => {
    const { outputs, cue, volume } = event.data ?? ({} as Envelope);
    if (!Array.isArray(outputs) || !outputs.includes(thisOutput)) return;
    if (!cue || !CUE_KINDS.includes(cue.kind)) return;
    onCue(cue, Math.min(1, Math.max(0, Number(volume) || 0)));
  };
  channel.addEventListener('message', handler);
  return () => channel.removeEventListener('message', handler);
}
