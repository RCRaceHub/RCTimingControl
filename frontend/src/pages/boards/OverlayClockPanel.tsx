import { formatCountdown, useCountdown } from '@/lib/useCountdown';
import type { AutoRunBoardDto, BoardRaceDto } from '@/lib/boardsApi';
import { cn } from '@/lib/utils';

/** What the panel reads from the race clock: `useBoardRaceClock`'s answer. */
export type OverlayClockText = {
  text: string | null;
  overrun: boolean;
  elapsedText: string | null;
  totalText: string | null;
};

/**
 * The overlay's Race clock part (experiment {@code overlayClock}): before a heat starts, the count to its start
 * (auto run's start time less the server's clock, so a viewer's own clock does not matter); while it runs, the time
 * so far of the race's length and the time left; once the time is up, the time left for the cars to finish in the
 * overrun colour. Without auto run there is no start time to count, so it names the heat that is on the grid or next.
 * Shows nothing when there is no race and nothing waiting.
 *
 * @param race        the race on track, or null between races
 * @param nextLabel   the next race's label, for the count when nothing is on track
 * @param autoRun     auto run as the Now/Next board gives it, null when it is off
 * @param clock       the clock text from {@code useBoardRaceClock}
 * @param panelClass  the theme's panel colours
 * @param mutedClass  the theme's muted text colour
 * @param overrunColour the club's colour for the time-up state, or null for the theme's red
 */
export function OverlayClockPanel({ race, nextLabel, autoRun, clock, panelClass, mutedClass, overrunColour }: {
  race: BoardRaceDto | null;
  nextLabel: string | null;
  autoRun: AutoRunBoardDto | null | undefined;
  clock: OverlayClockText;
  panelClass: string;
  mutedClass: string;
  overrunColour: string | null;
}) {
  const left = useCountdown(autoRun?.phase === 'WAITING' ? autoRun.startAt : null, autoRun?.serverTime);
  const live = race?.status === 'RUNNING' || race?.status === 'STOPPED';

  let caption: string;
  let big: string;
  let overrun = false;
  if (live && clock.text !== null) {
    overrun = clock.overrun;
    if (overrun) {
      caption = 'Time up · finish within';
      big = clock.text;
    } else if (clock.totalText !== null) {
      caption = `Elapsed ${clock.elapsedText} of ${clock.totalText}${race?.status === 'STOPPED' ? ' · stopped' : ''}`;
      big = `Left ${clock.text}`;
    } else {
      caption = race?.status === 'STOPPED' ? 'Elapsed · stopped' : 'Elapsed';
      big = clock.text;
    }
  } else {
    // The race itself only while it is on the grid or waiting for its clock; a finished or pending one is not "next"
    const label = race?.status === 'GRID' || live ? race.label : nextLabel;
    if (!label) return null;
    if (left !== null) {
      caption = `${label} · starts in`;
      big = formatCountdown(left);
    } else {
      caption = race?.status === 'GRID' ? 'On the grid' : 'Next';
      big = label;
    }
  }

  return (
    <section
      className={cn('rounded-lg px-4 py-2 text-center font-sans shadow-lg', panelClass)}
      aria-label="Race clock"
      role="timer"
    >
      <p className={cn('text-xs font-semibold uppercase tracking-wider', mutedClass, overrun && overrunColour === null && 'text-destructive')}
        style={overrun && overrunColour !== null ? { color: overrunColour } : undefined}>
        {caption}
      </p>
      <p
        className={cn('text-4xl font-bold tabular-nums', overrun && overrunColour === null && 'text-destructive')}
        style={overrun && overrunColour !== null ? { color: overrunColour } : undefined}
      >
        {big}
      </p>
    </section>
  );
}
