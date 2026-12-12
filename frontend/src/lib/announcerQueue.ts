/**
 * The announcer's one line of calls (experiment announcerQueue): calls say one at a time, ordered by how much they
 * matter, so race control's calls are always heard and nice-to-have calls never pile up.
 *
 * - {@code high} calls (horns' lead-ins, grid, countdown, stop, finish) go first. One that arrives while a lower call
 *   is playing cuts in: the playing call fades out, unless it has almost finished, when it is let finish.
 * - {@code medium} calls (next race, running order) wait their turn and are never dropped. A high call cuts one in
 *   only when it has a good while left, and then the medium call is said again afterwards.
 * - {@code low} calls (practice laps, car-by-car finishes) are dropped if they have waited longer than their
 *   {@code staleMs}, and every waiting one is cleared when a high call arrives.
 *
 * It has no sound of its own: each call says how to start itself, so it can be tested with plain functions. It runs on
 * the browser's one thread.
 */
export type Importance = 'high' | 'medium' | 'low';

/** A call being said. {@code done} settles when it has ended or been stopped; it never rejects. */
export interface ActiveCall {
  done: Promise<void>;
  /** Milliseconds left, or null when that cannot be known (the browser's own voice). */
  remainingMs(): number | null;
  /** Lowers the call to {@code level} (0 to 1) of its volume, or back to full with 1. Optional: a voice that cannot be lowered leaves it out. */
  duck?(level: number): void;
  /** Fades the call out over {@code fadeMs} and ends it ({@code done} then settles). */
  stop(fadeMs: number): void;
}

/** A call waiting its turn. */
export interface QueuedCall {
  importance: Importance;
  /** A call still waiting after this many milliseconds is dropped instead of said late; none means always said. */
  staleMs?: number;
  /** Starts saying the call. May be called again for a medium call that was cut in on. */
  start(): ActiveCall;
}

/** A playing low call with less than this left is let finish rather than faded out. */
export const LET_FINISH_LOW_MS = 400;
/** A playing medium call with less than this left is let finish before a high call. */
export const LET_FINISH_MEDIUM_MS = 2500;
/** The share of its volume speech keeps while a horn or beep plays over it. */
export const DUCK_LEVEL = 0.3;
/** How long a call that was told to stop may take to settle before the queue moves on without it. */
export const STOP_GRACE_MS = 1000;
/** How long a call fades out when cut in on or silenced. */
export const FADE_MS = 150;

const RANK: Record<Importance, number> = { high: 0, medium: 1, low: 2 };

interface Waiting {
  call: QueuedCall;
  queuedAt: number;
}

interface Playing {
  call: QueuedCall;
  handle: ActiveCall;
  /** Told to stop already: a second high call must not stop or re-queue it again. */
  stopping: boolean;
}

export class AnnouncerQueue {
  private waiting: Waiting[] = [];
  private playing: Playing | null = null;
  private duckUntil = 0;
  private duckTimer: ReturnType<typeof setTimeout> | null = null;

  private readonly now: () => number;

  constructor(now: () => number = () => Date.now()) {
    this.now = now;
  }

  /** Adds a call; a high one may cut in on what is playing. */
  enqueue(call: QueuedCall) {
    // A high call is for the moment: no low call waiting is worth saying after it
    if (call.importance === 'high') this.waiting = this.waiting.filter((w) => w.call.importance !== 'low');
    this.insert({ call, queuedAt: this.now() });
    if (this.playing === null) {
      this.pump();
    } else if (call.importance === 'high') {
      this.cutIn();
    }
  }

  /** Stops what is being said and forgets every call waiting, for the Silence button. */
  clear() {
    this.waiting = [];
    if (this.playing) this.stopPlaying(this.playing);
  }

  /**
   * Lowers whatever is being said for {@code ms} milliseconds, for a horn, tick or beep that plays over it, then
   * brings it back. A second duck before the first ends extends it.
   */
  duck(ms: number) {
    const until = this.now() + ms;
    this.duckUntil = Math.max(this.duckUntil, until);
    const target = this.playing;
    if (target === null || !target.handle.duck) return;
    target.handle.duck(DUCK_LEVEL);
    if (this.duckTimer !== null) clearTimeout(this.duckTimer);
    // Until the longest duck so far ends, so a short beep under a long horn does not end it early
    this.duckTimer = setTimeout(() => {
      this.duckTimer = null;
      if (this.playing === target) target.handle.duck?.(1);
    }, this.duckUntil - this.now());
  }

  /** How many calls are waiting, for tests. */
  get waitingCount(): number {
    return this.waiting.length;
  }

  /** Puts the call after every call of the same or higher importance. */
  private insert(item: Waiting, atFront = false) {
    const rank = RANK[item.call.importance];
    let at = this.waiting.length;
    for (let i = 0; i < this.waiting.length; i++) {
      const r = RANK[this.waiting[i].call.importance];
      if (atFront ? r >= rank : r > rank) {
        at = i;
        break;
      }
    }
    this.waiting.splice(at, 0, item);
  }

  private cutIn() {
    const current = this.playing;
    if (current === null || current.call.importance === 'high') return;
    // Already fading out for an earlier call: nothing more to do, and a medium call must not be queued twice
    if (current.stopping) return;
    const left = current.handle.remainingMs();
    const letFinish = current.call.importance === 'low' ? LET_FINISH_LOW_MS : LET_FINISH_MEDIUM_MS;
    if (left !== null && left < letFinish) return;
    if (current.call.importance === 'medium') {
      this.insert({ call: current.call, queuedAt: this.now() }, true);
    }
    this.stopPlaying(current);
  }

  /** Tells the playing call to stop, and moves on without it if it has not settled a moment later. */
  private stopPlaying(current: Playing) {
    if (current.stopping) return;
    current.stopping = true;
    current.handle.stop(FADE_MS);
    setTimeout(() => {
      if (this.playing === current) {
        this.playing = null;
        this.pump();
      }
    }, FADE_MS + STOP_GRACE_MS);
  }

  private pump() {
    while (this.waiting.length > 0) {
      const next = this.waiting.shift()!;
      const { call } = next;
      if (call.staleMs !== undefined && this.now() - next.queuedAt > call.staleMs) continue;
      let handle: ActiveCall;
      try {
        handle = call.start();
      } catch (error) {
        console.warn('A call could not start:', error);
        continue;
      }
      if (this.now() < this.duckUntil) handle.duck?.(DUCK_LEVEL);
      const playing: Playing = { call, handle, stopping: false };
      this.playing = playing;
      void handle.done.catch(() => undefined).then(() => {
        if (this.playing === playing) {
          this.playing = null;
          this.pump();
        }
      });
      return;
    }
  }
}
