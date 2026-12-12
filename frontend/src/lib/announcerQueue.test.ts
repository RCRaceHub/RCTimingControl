import { describe, expect, it, vi } from 'vitest';
import { AnnouncerQueue, type ActiveCall, type Importance, type QueuedCall } from './announcerQueue';

/** A call that plays until the test ends it, and can say how much is left. */
function call(name: string, importance: Importance, log: string[], opts: { left?: number | null; staleMs?: number } = {}) {
  let finish: () => void = () => undefined;
  const item: QueuedCall & { end: () => void } = {
    importance,
    staleMs: opts.staleMs,
    start(): ActiveCall {
      log.push(`start ${name}`);
      const done = new Promise<void>((resolve) => {
        finish = resolve;
      });
      return {
        done,
        duck: (level) => log.push(`duck ${name} ${level}`),
        remainingMs: () => (opts.left === undefined ? 5000 : opts.left),
        stop: () => {
          log.push(`stop ${name}`);
          finish();
        },
      };
    },
    end: () => finish(),
  };
  return item;
}

const tick = () => new Promise<void>((resolve) => setTimeout(resolve, 0));

describe('AnnouncerQueue', () => {
  it('says calls one at a time, in order within an importance', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const a = call('a', 'medium', log);
    q.enqueue(a);
    q.enqueue(call('b', 'medium', log));
    expect(log).toEqual(['start a']);
    a.end();
    await tick();
    expect(log).toEqual(['start a', 'start b']);
  });

  it('says a waiting high call before a waiting low one', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const first = call('first', 'high', log);
    q.enqueue(first);
    q.enqueue(call('low', 'low', log));
    q.enqueue(call('high', 'high', log));
    first.end();
    await tick();
    expect(log).toEqual(['start first', 'start high']);
  });

  it('drops a low call that waited past its limit but keeps a medium one', async () => {
    let now = 0;
    const log: string[] = [];
    const q = new AnnouncerQueue(() => now);
    const first = call('first', 'high', log);
    q.enqueue(first);
    q.enqueue(call('stale', 'low', log, { staleMs: 8000 }));
    q.enqueue(call('next', 'medium', log));
    now = 20000;
    first.end();
    await tick();
    expect(log).toEqual(['start first', 'start next']);
  });

  it('a high call fades out a low call that has plenty left, and clears the waiting low calls', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.enqueue(call('lap1', 'low', log));
    q.enqueue(call('lap2', 'low', log));
    q.enqueue(call('stop', 'high', log));
    await tick();
    expect(log).toEqual(['start lap1', 'stop lap1', 'start stop']);
    expect(q.waitingCount).toBe(0);
  });

  it('lets a low call that is nearly finished end before the high call', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const lap = call('lap', 'low', log, { left: 200 });
    q.enqueue(lap);
    q.enqueue(call('go', 'high', log));
    expect(log).toEqual(['start lap']);
    lap.end();
    await tick();
    expect(log).toEqual(['start lap', 'start go']);
  });

  it('never cuts one high call with another', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const grid = call('grid', 'high', log);
    q.enqueue(grid);
    q.enqueue(call('go', 'high', log));
    expect(log).toEqual(['start grid']);
    grid.end();
    await tick();
    expect(log).toEqual(['start grid', 'start go']);
  });

  it('cuts in on a long medium call and says it again afterwards', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.enqueue(call('next race', 'medium', log, { left: 9000 }));
    q.enqueue(call('time', 'high', log));
    await tick();
    expect(log).toEqual(['start next race', 'stop next race', 'start time']);
    expect(q.waitingCount).toBe(1);
  });

  it('lets a medium call with a few seconds left finish before a high call', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const next = call('next', 'medium', log, { left: 1500 });
    q.enqueue(next);
    q.enqueue(call('time', 'high', log));
    expect(log).toEqual(['start next']);
    next.end();
    await tick();
    expect(log).toEqual(['start next', 'start time']);
  });

  it('fades the playing call when its time left cannot be known', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.enqueue(call('voice', 'low', log, { left: null }));
    q.enqueue(call('time', 'high', log));
    await tick();
    expect(log).toEqual(['start voice', 'stop voice', 'start time']);
  });

  it('clear stops the playing call and forgets the waiting ones', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.enqueue(call('a', 'medium', log));
    q.enqueue(call('b', 'medium', log));
    q.clear();
    await tick();
    expect(log).toEqual(['start a', 'stop a']);
    expect(q.waitingCount).toBe(0);
  });

  it('ducks the playing call under a horn and restores it afterwards', () => {
    vi.useFakeTimers();
    try {
      const log: string[] = [];
      const q = new AnnouncerQueue();
      q.enqueue(call('lap', 'low', log));
      q.duck(1200);
      expect(log).toEqual(['start lap', 'duck lap 0.3']);
      vi.advanceTimersByTime(1300);
      expect(log).toEqual(['start lap', 'duck lap 0.3', 'duck lap 1']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('does not re-queue a medium call twice when two high calls arrive while it fades', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.enqueue(call('next race', 'medium', log, { left: 9000 }));
    q.enqueue(call('grid', 'high', log));
    q.enqueue(call('time', 'high', log));
    await tick();
    expect(log.filter((l) => l === 'stop next race')).toHaveLength(1);
    expect(q.waitingCount).toBe(2);
  });

  it('a short beep under a long horn does not end the duck early', () => {
    vi.useFakeTimers();
    try {
      const log: string[] = [];
      const q = new AnnouncerQueue();
      q.enqueue(call('lap', 'low', log));
      q.duck(1200);
      q.duck(300);
      vi.advanceTimersByTime(500);
      expect(log).not.toContain('duck lap 1');
      vi.advanceTimersByTime(800);
      expect(log).toContain('duck lap 1');
    } finally {
      vi.useRealTimers();
    }
  });

  it('a call that starts during a duck starts ducked', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    q.duck(5000);
    q.enqueue(call('lap', 'low', log));
    expect(log).toEqual(['start lap', 'duck lap 0.3']);
  });

  it('moves on without a stopped call that never settles', () => {
    vi.useFakeTimers();
    try {
      const log: string[] = [];
      const q = new AnnouncerQueue();
      const stuck: QueuedCall = {
        importance: 'low',
        start: () => ({ done: new Promise<void>(() => undefined), remainingMs: () => null, stop: () => undefined }),
      };
      q.enqueue(stuck);
      q.enqueue(call('time', 'high', log));
      expect(log).toEqual([]);
      vi.advanceTimersByTime(1200);
      expect(log).toEqual(['start time']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('skips a call that throws when it starts', async () => {
    const log: string[] = [];
    const q = new AnnouncerQueue();
    const first = call('first', 'high', log);
    q.enqueue(first);
    q.enqueue({ importance: 'medium', start: () => { throw new Error('no audio'); } });
    q.enqueue(call('after', 'medium', log));
    first.end();
    await tick();
    expect(log).toEqual(['start first', 'start after']);
  });
});
