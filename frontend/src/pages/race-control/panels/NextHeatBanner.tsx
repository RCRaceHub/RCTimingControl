import { Button } from '@/components/ui/button';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

type Props = {
  /** The race after the one on screen that is still waiting, or null when none is left. */
  next: RunOrderItemDto | null;
  /** The next race's heading, as the cockpit writes it. */
  title: string;
  /** True when the next race is a final that cannot be called yet: the button is left out and the strip says why. */
  blocked?: boolean;
  /** Selects the next race and calls its grid. */
  onOpen: () => void;
  /** True while the grid call is being sent. */
  busy?: boolean;
};

/**
 * Strip above a finished race's result offering the next heat as one button (experiment "Next heat button"). Without
 * it the director finds the heat in the run order, selects it, then calls the grid. Space does the same when the
 * race keys experiment is also on. The result stays on screen below.
 */
export function NextHeatBanner({ next, title, onOpen, busy = false, blocked = false }: Props) {
  if (!next) {
    return (
      <p className="rounded-md border bg-muted/40 p-3 text-sm text-muted-foreground" data-testid="no-next-heat">
        No more heats are waiting.
      </p>
    );
  }
  return (
    <div className="flex flex-wrap items-center gap-3 rounded-md border border-success bg-success/10 p-3" data-testid="next-heat">
      <p className="text-sm">
        <span className="font-semibold">Next:</span> {title}
      </p>
      {blocked ? (
        <p className="ml-auto text-sm text-destructive">Qualifying heats for this final are still to finish.</p>
      ) : (
        <Button className="ml-auto pointer-coarse:min-h-11" onClick={onOpen} disabled={busy}>
          {busy ? 'Calling grid…' : 'Open and call grid'}
        </Button>
      )}
    </div>
  );
}
