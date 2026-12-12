import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const sounds = vi.hoisted(() => ({
  playStartHorn: vi.fn(() => 1200),
  playFinishHorn: vi.fn(() => 1800),
  playTick: vi.fn(),
  playLapBeep: vi.fn(),
  playElement: vi.fn(),
  setOutputTarget: vi.fn(),
  startHornMs: vi.fn(() => 1200),
  finishHornMs: vi.fn(() => 1800),
}));
vi.mock('@/lib/sounds', () => sounds);
vi.mock('@/lib/speech', () => ({
  speakWithBrowser: vi.fn(),
  browserVoiceBusy: vi.fn(() => false),
  cancelBrowserSpeech: vi.fn(),
}));
vi.mock('@/lib/adminApi', () => ({ adminApi: { competitors: { previewSpeech: vi.fn() } } }));

const posted: unknown[] = [];
const handlers: Array<(e: { data: unknown }) => void> = [];
class FakeChannel {
  postMessage(message: unknown) {
    posted.push(message);
  }
  addEventListener(_: string, handler: (e: { data: unknown }) => void) {
    handlers.push(handler);
  }
  removeEventListener() {}
}
vi.stubGlobal('BroadcastChannel', FakeChannel);

import { adminApi } from '@/lib/adminApi';
import { browserVoiceBusy, cancelBrowserSpeech, speakWithBrowser } from '@/lib/speech';
import { listenForCues, playCueHere, resetPresence, routeCue, setThisOutput, setVoiceSpeeds, silenceSpeech, speakPreview, speechPieces } from './audioOutput';
import { resetDeviceCache, saveOutputDevice } from './audioDevice';
import { LOCAL_OUTPUT_ID, resetRoutingCache, saveRouting } from './audioRouting';

/** An output page for this id says it is open. */
const emit = (data: unknown) => handlers.forEach((h) => h({ data }));
const open = (id: string) => emit({ presence: id });

const routing = (routes: Record<string, string[]>) => saveRouting({
  outputs: [
    { id: LOCAL_OUTPUT_ID, name: 'Race control', pan: 'both' },
    { id: 'rostrum', name: 'Rostrum', pan: 'left' },
  ],
  routes,
});

describe('routeCue', () => {
  beforeEach(() => {
    localStorage.clear();
    resetDeviceCache();
    resetRoutingCache();
    posted.length = 0;
    resetPresence();
    vi.clearAllMocks();
    setThisOutput(LOCAL_OUTPUT_ID);
  });

  it('plays here and tells no one when the sound is not routed', () => {
    const ms = routeCue('startHorn', 0.8, { kind: 'horn', horn: 'start' });
    expect(sounds.playStartHorn).toHaveBeenCalledOnce();
    expect(ms).toBe(1200);
    expect(posted).toEqual([]);
  });

  it('sends a sound ticked only for another output there, and still reports a horn\'s length', () => {
    routing({ startHorn: ['rostrum'] });
    routeCue('lapBeep', 1, { kind: 'lapBeep', pace: 'onPace' });
    open('rostrum');
    posted.length = 0;
    const ms = routeCue('startHorn', 0.8, { kind: 'horn', horn: 'start' });
    expect(sounds.playStartHorn).not.toHaveBeenCalled();
    expect(ms).toBe(1200);
    expect(posted).toEqual([{ outputs: ['rostrum'], volume: 0.8, cue: { kind: 'horn', horn: 'start' } }]);
  });

  it('plays here and sends to the other outputs when both are ticked', () => {
    routing({ raceCalls: [LOCAL_OUTPUT_ID, 'rostrum'] });
    routeCue('lapBeep', 1, { kind: 'lapBeep', pace: 'onPace' });
    open('rostrum');
    posted.length = 0;
    routeCue('raceCalls', 0.5, { kind: 'speech', text: 'Race started.' });
    expect(speakWithBrowser).toHaveBeenCalledWith('Race started.', 0.5, 1);
    expect(posted).toHaveLength(1);
  });

  it('speaks a call at its own speed times the master speed while the voice grid is on', () => {
    setVoiceSpeeds({ master: 1.2, speeds: { raceCalls: 1.5 } });
    routeCue('raceCalls', 0.5, { kind: 'speech', text: 'Race started.' });
    expect(speakWithBrowser).toHaveBeenLastCalledWith('Race started.', 0.5, 1.8);
    routeCue('carFinish', 0.5, { kind: 'speech', text: 'Car 3.' });
    expect(speakWithBrowser).toHaveBeenLastCalledWith('Car 3.', 0.5, 1.2);
    setVoiceSpeeds(null);
    routeCue('raceCalls', 0.5, { kind: 'speech', text: 'Race stopped.' });
    expect(speakWithBrowser).toHaveBeenLastCalledWith('Race stopped.', 0.5, 1);
  });

  it('plays nothing, and reports no horn, when the sound is ticked nowhere', () => {
    routing({ startHorn: [], lapBeep: [] });
    routeCue('lapBeep', 1, { kind: 'lapBeep', pace: 'faster' });
    expect(sounds.playLapBeep).not.toHaveBeenCalled();
    expect(routeCue('startHorn', 1, { kind: 'horn', horn: 'start' })).toBe(0);
    expect(posted).toEqual([]);
  });

  it('plays here instead when the output page it was sent to is not open', () => {
    routing({ startHorn: ['rostrum'] });
    // No output page has said it is open
    expect(routeCue('startHorn', 0.8, { kind: 'horn', horn: 'start' })).toBe(1200);
    expect(sounds.playStartHorn).toHaveBeenCalledOnce();
    expect(posted).toEqual([]);
  });

  it('pans an output page by its side and picks up its sound card', () => {
    routing({});
    setThisOutput('rostrum');
    saveOutputDevice('rostrum', { deviceId: 'card-2', label: 'Card 2' });
    playCueHere({ kind: 'horn', horn: 'tick' }, 1);
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: 'card-2', pan: -1 });
  });

  it('keeps race control on its chosen sound card for every sound, including a preview', () => {
    saveOutputDevice(LOCAL_OUTPUT_ID, { deviceId: 'usb', label: 'USB' });
    routeCue('startHorn', 0.8, { kind: 'horn', horn: 'start' });
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: 'usb', pan: 0 });
    saveOutputDevice(LOCAL_OUTPUT_ID, null);
    speakPreview('Test', 1);
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: null, pan: 0 });
    expect(speakWithBrowser).toHaveBeenCalledWith('Test', 1, 1);
  });

  it('says a line as audio, not with the browser voice, when race control has a sound card chosen', () => {
    saveOutputDevice(LOCAL_OUTPUT_ID, { deviceId: 'usb', label: 'USB' });
    speakPreview('Test', 1);
    expect(speakWithBrowser).not.toHaveBeenCalled();
  });

  it('sends the default target again when a tab with no sound card follows one that had a card', () => {
    saveOutputDevice(LOCAL_OUTPUT_ID, { deviceId: 'usb', label: 'USB' });
    playCueHere({ kind: 'horn', horn: 'tick' }, 1);
    setThisOutput('pits');
    playCueHere({ kind: 'horn', horn: 'tick' }, 1);
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: null, pan: 0 });
  });

  it('keeps the side of an output whose page is not open when race control plays for it', () => {
    routing({ startHorn: ['rostrum'] });
    routeCue('startHorn', 1, { kind: 'horn', horn: 'start' });
    expect(sounds.playStartHorn).toHaveBeenCalledOnce();
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: null, pan: -1 });
    routeCue('lapBeep', 1, { kind: 'lapBeep', pace: 'onPace' });
    expect(sounds.setOutputTarget).toHaveBeenLastCalledWith({ deviceId: null, pan: 0 });
  });

  it('puts a spoken line\'s side back before it plays, whatever sounded in between', async () => {
    routing({ raceCalls: ['rostrum'] });
    routeCue('raceCalls', 1, { kind: 'speech', text: 'Race started.' });
    routeCue('lapBeep', 1, { kind: 'lapBeep', pace: 'onPace' });
    await vi.waitFor(() => expect(sounds.setOutputTarget).toHaveBeenCalledWith({ deviceId: null, pan: -1 }));
  });

  it('splits a long spoken line into pieces the speech preview takes', () => {
    const line = `Running order: ${Array.from({ length: 12 }, (_, i) => `${i + 1}, Driver Number${i}`).join('. ')}.`;
    const pieces = speechPieces(line);
    expect(pieces.length).toBeGreaterThan(1);
    expect(pieces.every((p) => p.length <= 100)).toBe(true);
    expect(pieces.join(' ').replace(/\s+/g, ' ')).toBe(line);
    expect(speechPieces('Race started.')).toEqual(['Race started.']);
  });

  it('gives an output page only the cues meant for it', () => {
    setThisOutput('rostrum');
    const heard = vi.fn();
    listenForCues(heard);
    const cue = { kind: 'speech', text: 'Hi' };
    emit({ outputs: ['pits'], volume: 1, cue });
    emit({ outputs: ['rostrum'], volume: 0.4, cue });
    expect(heard).toHaveBeenCalledOnce();
    expect(heard).toHaveBeenCalledWith(cue, 0.4);
  });
});

describe('spoken line queue', () => {
  beforeEach(() => {
    localStorage.clear();
    resetDeviceCache();
    resetRoutingCache();
    posted.length = 0;
    resetPresence();
    vi.clearAllMocks();
    vi.useRealTimers();
  });

  it('says a line at the speed it was sent with on the browser voice', () => {
    setThisOutput(LOCAL_OUTPUT_ID);
    playCueHere({ kind: 'speech', text: 'Alex, 12.34', rate: 1.4 }, 1);
    expect(speakWithBrowser).toHaveBeenCalledWith('Alex, 12.34', 1, 1.4);
  });

  it('drops an optional line when the browser voice is already busy, but not a required one', () => {
    setThisOutput(LOCAL_OUTPUT_ID);
    vi.mocked(browserVoiceBusy).mockReturnValue(true);
    playCueHere({ kind: 'speech', text: 'Optional', staleMs: 8000 }, 1);
    playCueHere({ kind: 'speech', text: 'Required' }, 1);
    expect(speakWithBrowser).toHaveBeenCalledTimes(1);
    expect(speakWithBrowser).toHaveBeenCalledWith('Required', 1, 1);
    vi.mocked(browserVoiceBusy).mockReturnValue(false);
  });

  it('drops a line that waited past its limit behind slower ones, and says the one that did not', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(0);
    saveOutputDevice('rostrum', { deviceId: 'card-1', label: 'Card' });
    setThisOutput('rostrum');
    let finishFirst: () => void = () => undefined;
    const previewSpeech = vi.mocked(adminApi.competitors.previewSpeech);
    previewSpeech.mockImplementationOnce(() => new Promise((resolve) => {
      finishFirst = () => resolve(new Blob());
    }));
    previewSpeech.mockResolvedValue(new Blob());
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    sounds.playElement.mockImplementation((audio: HTMLAudioElement) => {
      queueMicrotask(() => audio.dispatchEvent(new Event('ended')));
    });

    playCueHere({ kind: 'speech', text: 'First' }, 1);
    playCueHere({ kind: 'speech', text: 'Stale', staleMs: 8000 }, 1);
    playCueHere({ kind: 'speech', text: 'Fresh', staleMs: 60000 }, 1);
    vi.setSystemTime(20000);
    await vi.waitFor(() => expect(previewSpeech).toHaveBeenCalledWith('First'));
    finishFirst();

    await vi.waitFor(() => expect(previewSpeech).toHaveBeenCalledWith('Fresh'));
    expect(previewSpeech).toHaveBeenCalledWith('First');
    expect(previewSpeech).not.toHaveBeenCalledWith('Stale');
  });

  it('silence stops the browser voice, forgets queued lines and tells the other tabs', async () => {
    saveOutputDevice('rostrum', { deviceId: 'card-1', label: 'Card' });
    setThisOutput('rostrum');
    const previewSpeech = vi.mocked(adminApi.competitors.previewSpeech);
    previewSpeech.mockReset();
    previewSpeech.mockImplementation(() => new Promise(() => undefined));

    playCueHere({ kind: 'speech', text: 'Playing' }, 1);
    playCueHere({ kind: 'speech', text: 'Waiting' }, 1);
    silenceSpeech();

    expect(cancelBrowserSpeech).toHaveBeenCalled();
    expect(posted).toContainEqual({ silence: true });
    expect(previewSpeech).not.toHaveBeenCalledWith('Waiting');
  });

  it('silence while Piper is still making a line keeps that line from being heard', async () => {
    saveOutputDevice('rostrum', { deviceId: 'card-1', label: 'Card' });
    setThisOutput('rostrum');
    let finish: () => void = () => undefined;
    const previewSpeech = vi.mocked(adminApi.competitors.previewSpeech);
    previewSpeech.mockReset();
    previewSpeech.mockImplementation(() => new Promise((resolve) => {
      finish = () => resolve(new Blob());
    }));
    sounds.playElement.mockClear();

    playCueHere({ kind: 'speech', text: 'Slow line' }, 1);
    await vi.waitFor(() => expect(previewSpeech).toHaveBeenCalledWith('Slow line'));
    silenceSpeech();
    finish();
    await new Promise((resolve) => setTimeout(resolve, 20));

    expect(sounds.playElement).not.toHaveBeenCalled();
  });

  it('a silence message from another tab stops this one without echoing it back', () => {
    posted.length = 0;
    emit({ silence: true });
    expect(cancelBrowserSpeech).toHaveBeenCalled();
    expect(posted).toEqual([]);
  });
});

describe('announcer queue in use', () => {
  beforeEach(async () => {
    localStorage.clear();
    resetDeviceCache();
    resetRoutingCache();
    posted.length = 0;
    resetPresence();
    vi.clearAllMocks();
    setThisOutput(LOCAL_OUTPUT_ID);
    const { setAnnouncerQueueEnabled } = await import('./audioOutput');
    setAnnouncerQueueEnabled(true);
  });

  afterEach(async () => {
    const { setAnnouncerQueueEnabled, silenceSpeech: silence } = await import('./audioOutput');
    silence(false);
    setAnnouncerQueueEnabled(false);
  });

  it('routes a race call as high importance and a car finish as low, and says the first at once', async () => {
    const { importanceOf } = await import('./audioOutput');
    expect(importanceOf('raceCalls')).toBe('high');
    expect(importanceOf('countdown')).toBe('high');
    expect(importanceOf('nextRace')).toBe('medium');
    expect(importanceOf('carFinish')).toBe('low');
    expect(importanceOf('practiceLaps')).toBe('low');
  });

  it('says a line through the browser voice and holds the next until the first has ended', () => {
    let ended: () => void = () => undefined;
    vi.mocked(speakWithBrowser).mockImplementationOnce((_t, _v, _r, onEnd) => {
      ended = onEnd ?? (() => undefined);
    });
    routeCue('raceCalls', 1, { kind: 'speech', text: 'Grid called' });
    routeCue('raceCalls', 1, { kind: 'speech', text: 'Start in ten' });
    expect(speakWithBrowser).toHaveBeenCalledTimes(1);
    ended();
    return vi.waitFor(() => expect(speakWithBrowser).toHaveBeenCalledTimes(2));
  });

  it('a race call clears waiting car finish calls and is said next', async () => {
    const said: string[] = [];
    const ends: Array<() => void> = [];
    vi.mocked(speakWithBrowser).mockImplementation((text, _v, _r, onEnd) => {
      said.push(text);
      ends.push(onEnd ?? (() => undefined));
    });
    routeCue('raceFinished', 1, { kind: 'speech', text: 'Race finished' });
    routeCue('carFinish', 1, { kind: 'speech', text: 'Car one, Alex' });
    routeCue('carFinish', 1, { kind: 'speech', text: 'Car two, Sam' });
    routeCue('countdown', 1, { kind: 'speech', text: 'Time' });
    expect(said).toEqual(['Race finished']);
    ends[0]();
    await vi.waitFor(() => expect(said).toEqual(['Race finished', 'Time']));
    ends[1]();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(said).toEqual(['Race finished', 'Time']);
  });

  it.each([
    ['startHorn', 'high'], ['finishHorn', 'high'], ['tick', 'high'], ['startLeadIn', 'high'], ['raceCalls', 'high'],
    ['stagger', 'high'], ['countdown', 'high'], ['raceFinished', 'high'], ['nextRace', 'medium'],
    ['runningOrder', 'medium'], ['carFinish', 'low'], ['practiceLaps', 'low'],
  ] as const)('%s is %s importance', async (sound, expected) => {
    const { importanceOf } = await import('./audioOutput');
    expect(importanceOf(sound)).toBe(expected);
  });
});
