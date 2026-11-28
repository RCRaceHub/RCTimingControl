import { Button } from '@/components/ui/button';
import { cn } from '@/lib/utils';
import { useTransponderHints } from '@/hooks/race-control/useTransponderHints';

type ListProps = {
  raceId: number;
  transponderNumber: string;
  /** The entry the referee has chosen in the dialog, so its hint can show as chosen. */
  selectedEntryId: string;
  /** Called with the entry of the tapped hint, to choose it in the dialog. */
  onPick: (entryId: string) => void;
};

/**
 * "Possible owners" of an unknown transponder, inside the link dialog (#836). A hint with an entry in this race has a
 * button that chooses that entry; the rest only inform, such as a driver who is already being timed. Shows nothing
 * when there are no hints.
 */
export function TransponderHintList({ raceId, transponderNumber, selectedEntryId, onPick }: ListProps) {
  const { hints } = useTransponderHints(raceId, transponderNumber);
  if (hints.length === 0) return null;
  return (
    <div className="space-y-2" data-testid="transponder-hints">
      <p className="text-sm font-medium">Possible owners</p>
      <ul className="space-y-1">
        {hints.map((hint) => {
          const entryId = hint.entryId;
          const chosen = entryId !== null && String(entryId) === selectedEntryId;
          return (
            <li
              key={`${hint.kind}-${hint.driverName}-${entryId ?? 'none'}`}
              className={cn(
                'flex items-center justify-between gap-2 rounded-md border px-3 py-2 text-sm',
                chosen && 'border-info bg-info/15',
              )}
            >
              <div className="min-w-0">
                <p className="truncate font-medium">
                  {hint.carNumber ? `Car ${hint.carNumber} — ` : ''}
                  {hint.driverName}
                </p>
                <p className="text-xs text-muted-foreground">{hint.detail}</p>
              </div>
              {entryId !== null && (
                <Button
                  type="button"
                  size="sm"
                  variant={chosen ? 'secondary' : 'outline'}
                  onClick={() => onPick(String(entryId))}
                >
                  {chosen ? 'Chosen' : 'Choose'}
                </Button>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

/** The best guess beside an unknown number on the cockpit, such as "possible: Dave Smith"; nothing when there is none. */
export function UnknownTransponderHintText({ raceId, transponderNumber }: { raceId: number; transponderNumber: string }) {
  const { hints } = useTransponderHints(raceId, transponderNumber);
  const best = hints[0];
  if (!best) return null;
  const more = hints.length > 1 ? ` +${hints.length - 1}` : '';
  return (
    <span className="text-xs text-muted-foreground" title={best.detail}>
      possible: {best.driverName}
      {more}
    </span>
  );
}
