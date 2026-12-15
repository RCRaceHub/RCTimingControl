import { useState } from 'react';
import type { WrongHeatDto } from '@/lib/raceControlApi';
import { Button } from '@/components/ui/button';

type Props = {
  flags: WrongHeatDto[];
  /** Counts the driver in this race: adds them and credits the laps. */
  onApprove: (transponderNumber: string) => void;
  /** Keeps the driver out of this race's results. */
  onDisapprove: (transponderNumber: string) => void;
  /** True while a decision is being saved. */
  busy?: boolean;
  /** Disapproves every waiting driver at once; the Disapprove all button shows only when this is given. */
  onDisapproveAll?: (transponderNumbers: string[]) => void;
};

function who(flag: WrongHeatDto): string {
  return `${flag.carNumber !== null ? `#${flag.carNumber} ` : ''}${flag.driverName}`;
}

function passingsText(count: number): string {
  return `${count} ${count === 1 ? 'passing' : 'passings'}`;
}

/**
 * Counts, for each waiting driver, how many times their passings have grown since the banner appeared, so a changed
 * count restarts that driver's flash (#1035). Flash only: no sound, and the list keeps its order so an Approve
 * button never moves under the cursor. The first sight of a driver does not flash.
 */
function useFlashCounts(flags: WrongHeatDto[]): Record<string, number> {
  const [state, setState] = useState<{ seen: Record<string, number>; counts: Record<string, number> }>({
    seen: {},
    counts: {},
  });
  // Adjusting state while rendering, as the link dialog does, so the count and the list agree in one pass
  const grown = flags.filter((f) => state.seen[f.transponderNumber] !== undefined && f.passings > state.seen[f.transponderNumber]);
  const changed = grown.length > 0 || flags.some((f) => state.seen[f.transponderNumber] !== f.passings);
  if (changed) {
    const counts = { ...state.counts };
    const seen: Record<string, number> = {};
    for (const f of flags) {
      seen[f.transponderNumber] = f.passings;
      if (grown.includes(f)) counts[f.transponderNumber] = (counts[f.transponderNumber] ?? 0) + 1;
    }
    setState({ seen, counts });
  }
  return state.counts;
}

/**
 * Banner for the race director and referee listing drivers whose transponders were seen in a heat they are not in. The
 * passings are not counted until an official approves the driver. A disapproved driver stays listed, quietly, so the
 * decision can be reversed.
 */
export function WrongHeatAlert({ flags, onApprove, onDisapprove, busy = false, onDisapproveAll }: Props) {
  const flashes = useFlashCounts(flags);
  const open = flags.filter((f) => f.status === 'OPEN');
  const disapproved = flags.filter((f) => f.status === 'DISAPPROVED');
  if (open.length === 0 && disapproved.length === 0) return null;
  return (
    <div className="flex flex-col gap-2">
      {open.length > 0 && (
        <div role="alert" className="rounded-md border border-destructive bg-destructive/10 p-3 flex flex-col gap-2">
          <div className="flex items-center gap-3">
            <p className="text-sm font-semibold text-destructive">
              {open.length > 1 && onDisapproveAll ? `${open.length} drivers in the wrong heat` : 'Driver in the wrong heat'}
            </p>
            {onDisapproveAll && open.length > 1 && (
              <Button
                size="sm"
                className="ml-auto"
                disabled={busy}
                onClick={() => onDisapproveAll(open.map((f) => f.transponderNumber))}
              >
                Disapprove all
              </Button>
            )}
          </div>
          <ul className="flex flex-col gap-1">
            {open.map((f) => (
              <li key={f.transponderNumber} className="relative flex flex-wrap items-center gap-3 text-sm">
                {(flashes[f.transponderNumber] ?? 0) > 0 && (
                  <span
                    key={flashes[f.transponderNumber]}
                    aria-hidden="true"
                    className="unknown-flash pointer-events-none absolute inset-0 rounded-md bg-destructive/50 ring-2 ring-destructive"
                  />
                )}
                <span>
                  {who(f)} (transponder <span className="font-mono">{f.transponderNumber}</span>) is racing here
                  {f.heat ? `, but belongs in ${f.heat}` : ''}. {passingsText(f.passings)} so far, not counted.
                </span>
                <span className="ml-auto flex gap-2">
                  <Button size="sm" variant="outline" disabled={busy} onClick={() => onApprove(f.transponderNumber)}>
                    Approve
                  </Button>
                  <Button size="sm" variant="ghost" disabled={busy} onClick={() => onDisapprove(f.transponderNumber)}>
                    Disapprove
                  </Button>
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {disapproved.length > 0 && (
        <ul className="flex flex-col gap-1 text-sm text-muted-foreground">
          {disapproved.map((f) => (
            <li key={f.transponderNumber} className="flex flex-wrap items-center gap-3">
              <span>
                {who(f)} (transponder <span className="font-mono">{f.transponderNumber}</span>) disapproved, passings
                not counted.
              </span>
              <Button
                size="sm"
                variant="ghost"
                className="ml-auto"
                disabled={busy}
                onClick={() => onApprove(f.transponderNumber)}
              >
                Approve after all
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
