import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useAnnouncements, type AnnouncerCue } from './useAnnouncements';
import type { AudioSettingsDto } from '@/lib/audioApi';

type Listener = { onFrame: (body: string) => void; onStatus: (status: string) => void };
const topics: Record<string, Listener> = {};
const unsubscribe = vi.fn();
vi.mock('@/lib/stompConnection', () => ({
  subscribeTopic: (topic: string, listener: Listener) => {
    topics[topic] = listener;
    return unsubscribe;
  },
}));

const routeCue = vi.fn<(route: string, volume: number, cue: Record<string, unknown>) => number>(() => 0);
vi.mock('@/lib/audioOutput', () => ({
  routeCue: (route: string, volume: number, cue: Record<string, unknown>) => routeCue(route, volume, cue),
}));

const settings = { announceLapBeep: true, announceRunningOrder: true, announceNextRace: true } as AudioSettingsDto;

function cue(over: Partial<AnnouncerCue>): AnnouncerCue {
  return {
    type: 'cue', id: String(Math.random()), at: Date.UTC(2026, 11, 3, 10, 0, 0), kind: 'gridCall',
    text: null, clipKey: null, route: 'raceCalls', horn: null, afterHorn: null, ...over,
  };
}

function send(raceId: number, event: object) {
  act(() => { topics[`/topic/race/${raceId}/audio`].onFrame(JSON.stringify(event)); });
}

beforeEach(() => {
  vi.useFakeTimers();
  routeCue.mockClear();
  unsubscribe.mockClear();
});
afterEach(() => {
  vi.useRealTimers();
});

describe('useAnnouncements server cues', () => {
  it('speaks a cue on the route the server names', () => {
    renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, cue({ text: 'Heat 1. 8 drivers to the grid.', route: 'raceCalls' }));

    expect(routeCue).toHaveBeenCalledWith('raceCalls', 0.8, { kind: 'speech', text: 'Heat 1. 8 drivers to the grid.' });
  });

  it('plays the clip the cue names, with its words as the fallback', () => {
    const { result } = renderHook(() => useAnnouncements({ raceId: 5, settings }));
    act(() => { result.current.setClipMap({ 'grid-11': '/clips/11.mp3' }); });

    send(5, cue({ text: 'Alex.', clipKey: 'grid-11', route: 'stagger' }));

    expect(routeCue).toHaveBeenCalledWith('stagger', 0.8,
      { kind: 'clip', url: '/clips/11.mp3', text: 'Alex.' });
  });

  it('sounds a horn, then speaks the line after the horn has ended', () => {
    renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, cue({ kind: 'go', text: 'Race started.', horn: 'start', afterHorn: 'start', route: 'startHorn' }));

    expect(routeCue).toHaveBeenCalledTimes(1);
    expect(routeCue.mock.calls[0][2]).toMatchObject({ kind: 'horn', horn: 'start' });
    act(() => { vi.advanceTimersByTime(5000); });
    expect(routeCue).toHaveBeenCalledTimes(2);
    expect(routeCue.mock.calls[1][2]).toEqual({ kind: 'speech', text: 'Race started.' });
  });

  it('plays two cues that arrive together', () => {
    renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, cue({ kind: 'startHorn', horn: 'start', route: 'startHorn' }));
    send(5, cue({ kind: 'staggerCall', text: 'Car 1, Alex.' }));

    expect(routeCue).toHaveBeenCalledTimes(2);
  });

  it('keeps the last calls, newest first, for the Audio panel', () => {
    const { result } = renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, cue({ kind: 'gridCall', text: 'Heat 1. 8 drivers to the grid.' }));
    send(5, cue({ kind: 'startHorn', horn: 'start', route: 'startHorn' }));

    expect(result.current.recentCalls.map((c) => c.text)).toEqual(['Start horn', 'Heat 1. 8 drivers to the grid.']);
  });

  it('starts the list again for another race', () => {
    const { result, rerender } = renderHook(({ raceId }) => useAnnouncements({ raceId, settings }),
      { initialProps: { raceId: 5 } });
    send(5, cue({ text: 'One.' }));

    rerender({ raceId: 6 });

    expect(result.current.recentCalls).toEqual([]);
    expect(unsubscribe).toHaveBeenCalled();
  });
});

describe('useAnnouncements other topic lines', () => {
  it('speaks the running order, worded as the club has', () => {
    renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, { type: 'running-order', positions: ['Alex', 'Sam'] });

    expect(routeCue).toHaveBeenCalledWith('runningOrder', 0.8,
      { kind: 'speech', text: 'Running order: 1, Alex. 2, Sam.' });
  });

  it('passes auto run\'s lead-in count on', () => {
    const onStartCountdown = vi.fn();
    renderHook(() => useAnnouncements({ raceId: 5, settings, onStartCountdown }));

    send(5, { type: 'start-countdown', seconds: 10 });

    expect(onStartCountdown).toHaveBeenCalledWith(10);
  });

  it('says auto run\'s next race warning unless next race calls are off', () => {
    renderHook(() => useAnnouncements({ raceId: 5, settings }));

    send(5, { type: 'next-race-warning', text: 'Next race in 2 minutes.' });

    expect(routeCue).toHaveBeenCalledWith('nextRace', 0.8, { kind: 'speech', text: 'Next race in 2 minutes.' });
  });
});

describe('useAnnouncements lap beep', () => {
  it('uses the clubs lap beep tone', () => {
    const { result } = renderHook(() => useAnnouncements({
      raceId: 5,
      settings: { ...settings, tuning: { lapBeepHz: 600, lapBeepMs: 300 } } as AudioSettingsDto,
    }));

    act(() => { result.current.playBeep('faster'); });

    expect(routeCue).toHaveBeenCalledWith('lapBeep', 0.8,
      expect.objectContaining({ kind: 'lapBeep', pace: 'faster', tone: { hz: 600, ms: 300 } }));
  });

  it('plays the plain lap beep for every pace when pace beeps are switched off', () => {
    const { result } = renderHook(() => useAnnouncements({
      raceId: 5, settings: { ...settings, paceBeeps: false } as AudioSettingsDto,
    }));

    act(() => { result.current.playBeep('faster'); });
    act(() => { result.current.playBeep('slower'); });

    expect(routeCue.mock.calls.map((c) => c[2].pace)).toEqual(['onPace', 'onPace']);
  });
});
