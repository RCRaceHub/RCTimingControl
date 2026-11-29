import { Fragment } from 'react';
import { cn } from '@/lib/utils';
import { Badge } from '@/components/ui/badge';
import type { RunOrderItemDto } from '@/lib/raceControlApi';
import { roundName } from '@/lib/format';
import { ClassSwatch } from '@/components/ClassSwatch';
import { ChevronDown, ChevronUp } from 'lucide-react';

/** Where a race sits in the day plan: its span's id and name and the plan day the span is on, from 1. */
export type RaceSpanPlace = { id: number; name: string; day: number };

type Props = {
  items: RunOrderItemDto[];
  selectedRaceId: number | null;
  onSelect: (raceId: number) => void;
  /** Moves a pending final earlier or later; given only to officials who may reorder the finals. */
  onMoveFinal?: (raceId: number, direction: 'UP' | 'DOWN') => void;
  /**
   * The day plan span and day each race belongs to (#882), by race id; races with none are not grouped. A change of
   * day shows a marker, and a change of span a heading, so qualifying, finals and the days are told apart.
   */
  spanOfRace?: Map<number, RaceSpanPlace>;
};

function statusBadge(status: RunOrderItemDto['status']) {
  switch (status) {
    case 'RUNNING':
      return <Badge className="bg-success text-success-foreground text-[10px] px-1.5 py-0">LIVE</Badge>;
    case 'GRID':
      return <Badge className="bg-warning text-warning-foreground text-[10px] px-1.5 py-0">GRID</Badge>;
    case 'STOPPED':
      return <Badge variant="outline" className="text-[10px] px-1.5 py-0">STOPPED</Badge>;
    case 'FINISHED':
      return <Badge variant="secondary" className="text-[10px] px-1.5 py-0">DONE</Badge>;
    default:
      return null;
  }
}

/** The heading a heat sits under (#770): its round, with every final under one Finals heading. */
function roundHeading(item: RunOrderItemDto) {
  if (item.roundType === 'FINAL') return 'Finals';
  if (item.roundType === 'QUALIFIER') return `Qualifier ${item.roundNumber}`;
  return `Practice ${item.roundNumber}`;
}

/** Under the class name: the final's letter where it is one, then the heat. */
function heatLabel(item: RunOrderItemDto) {
  return item.roundType === 'FINAL' && item.finalLetter ? `${roundName(item)} · Heat ${item.heatNumber}` : `Heat ${item.heatNumber}`;
}

function raceLabel(item: RunOrderItemDto) {
  return `${roundName(item, true)} • ${item.className}`;
}

/** True when this race is on a later plan day than the one before it, where a day marker goes. */
function newDay(items: RunOrderItemDto[], index: number, spanOfRace?: Map<number, RaceSpanPlace>) {
  if (index === 0 || !spanOfRace) return false;
  const before = spanOfRace.get(items[index - 1].raceId);
  const here = spanOfRace.get(items[index].raceId);
  return before !== undefined && here !== undefined && before.day !== here.day;
}

export function RunOrderPanel({ items, selectedRaceId, onSelect, onMoveFinal, spanOfRace }: Props) {
  if (items.length === 0) {
    return (
      <div className="p-4 text-sm text-muted-foreground">No races scheduled.</div>
    );
  }

  // The finals can only be moved about when one runs in legs (the server enforces this and the rules on Bump Up)
  // The next race to run is marked while nothing is on the grid or on track
  const busy = items.some((i) => i.status === 'GRID' || i.status === 'RUNNING' || i.status === 'STOPPED');
  const nextRaceId = busy ? null : items.find((i) => i.status === 'PENDING')?.raceId ?? null;
  const canReorder = onMoveFinal !== undefined && items.some((i) => i.finalLetter !== null && i.heatNumber > 1);
  return (
    <div className="flex flex-col gap-0.5 p-2">
      {items.map((item, index) => (
        <Fragment key={item.raceId}>
          {newDay(items, index, spanOfRace) && (
            <div
              role="separator"
              className="mx-1 my-3 rounded-md bg-primary px-3 py-1.5 text-center text-xs font-bold uppercase tracking-wide text-primary-foreground"
              data-testid="run-order-day"
            >
              End of day {spanOfRace?.get(items[index - 1].raceId)?.day} · Start of day {spanOfRace?.get(item.raceId)?.day}
            </div>
          )}
          {spanOfRace?.get(item.raceId) !== undefined
            && (index === 0 || spanOfRace.get(items[index - 1].raceId)?.id !== spanOfRace.get(item.raceId)?.id
              || newDay(items, index, spanOfRace)) && (
            <h3 className={cn('border-b-2 border-primary/40 px-3 pb-1 pt-2 text-xs font-bold uppercase tracking-wide', index > 0 && !newDay(items, index, spanOfRace) && 'mt-3')}
                data-testid="run-order-span">
              {spanOfRace.get(item.raceId)?.name}
            </h3>
          )}
          {(index === 0 || roundHeading(items[index - 1]) !== roundHeading(item)
            || spanOfRace?.get(items[index - 1].raceId)?.id !== spanOfRace?.get(item.raceId)?.id) && (
            <h4 className={cn('px-3 pt-1 text-[10px] font-semibold uppercase tracking-wide text-muted-foreground', index > 0 && 'mt-2')}>
              {roundHeading(item)}
            </h4>
          )}
          <div className="flex items-center gap-1">
            <button
              onClick={() => onSelect(item.raceId)}
              className={cn(
                'min-w-0 flex-1 text-left px-3 py-2 short:py-1 rounded-md text-xs transition-colors',
                'flex items-center justify-between gap-2',
                selectedRaceId === item.raceId
                  ? 'bg-primary/15 text-primary font-semibold'
                  : item.status === 'FINISHED'
                  ? 'text-muted-foreground/60 hover:bg-muted'
                  : 'text-foreground hover:bg-muted',
              )}
            >
              <div className="min-w-0">
                <div className="truncate font-medium">
                  <ClassSwatch colour={item.classColour} className="mr-1.5" />
                  {item.className}
                </div>
                <div className="text-muted-foreground truncate">{heatLabel(item)}</div>
              </div>
              <div className="shrink-0">
                {item.raceId === nextRaceId ? (
                  <Badge variant="outline" className="text-[10px] px-1.5 py-0">NEXT</Badge>
                ) : (
                  statusBadge(item.status)
                )}
              </div>
            </button>
            {canReorder && item.finalLetter !== null && item.status === 'PENDING' && (
              <div className="flex shrink-0 flex-col">
                <button
                  type="button"
                  aria-label={`Move ${raceLabel(item)} earlier`}
                  disabled={index === 0}
                  onClick={() => onMoveFinal?.(item.raceId, 'UP')}
                  className="rounded p-0.5 text-muted-foreground hover:bg-muted disabled:opacity-30"
                >
                  <ChevronUp className="h-3.5 w-3.5" />
                </button>
                <button
                  type="button"
                  aria-label={`Move ${raceLabel(item)} later`}
                  disabled={index === items.length - 1}
                  onClick={() => onMoveFinal?.(item.raceId, 'DOWN')}
                  className="rounded p-0.5 text-muted-foreground hover:bg-muted disabled:opacity-30"
                >
                  <ChevronDown className="h-3.5 w-3.5" />
                </button>
              </div>
            )}
          </div>
        </Fragment>
      ))}
    </div>
  );
}
