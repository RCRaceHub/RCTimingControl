import { useEffect, useMemo, useReducer, useState } from 'react';
import { useQueries } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { getRaceEntries, type RunOrderItemDto } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import { useApplyHeatLayout, useSetHeatLock } from '@/hooks/race-control/useHeatBoard';
import {
  clashCount, heatClashes, heatDraftReducer, newHeatDraft, planBalance, previousText, refusal, sizes,
  type BalanceMode, type HeatLayout,
} from '@/lib/heatDraft';
import { getApiErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { isEntryDrag, readEntryDrag, startEntryDrag } from '@/lib/dragEntry';

type Props = {
  /** The heats of the selected race's round and class, in heat order. */
  heats: RunOrderItemDto[];
  canMove: boolean;
  allRounds: boolean;
};

/**
 * The heat organiser board (experiment heatBoard, #1115): a column per heat with a card per driver showing the grid
 * place (the car number), how they did in the class's earlier rounds and a lock. Dragging a card to another column
 * or onto another card changes a working copy only; the draft bar shows how many changes are staged and the heat
 * sizes, with Undo, Redo, Discard and Apply. Apply sends every step in one request, which the server keeps entirely
 * or not at all. Locks are saved at once and shared with every laptop; they can only be changed while nothing is
 * staged, so the working copy never disagrees with the server about them. A heat that has been called is read-only.
 */
export function HeatBoard({ heats, canMove, allRounds }: Props) {
  const results = useQueries({
    queries: heats.map(h => ({
      queryKey: raceControlQueryKeys.raceEntries(h.raceId),
      queryFn: () => getRaceEntries(h.raceId),
    })),
  });
  const apply = useApplyHeatLayout();
  const lock = useSetHeatLock();
  const [dropTarget, setDropTarget] = useState<number | null>(null);
  const [balancing, setBalancing] = useState(false);
  const [balanceMode, setBalanceMode] = useState<BalanceMode>('SIZES');

  const loaded = results.every(r => r.data);
  // The results array changes identity each render, so the layout follows when each answer was last updated
  const signature = results.map(r => r.dataUpdatedAt).join(',');
  const serverLayout = useMemo<HeatLayout>(
    () => Object.fromEntries(heats.map((h, i) => [h.raceId, results[i]?.data ?? []])),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [heats, signature],
  );
  const [draft, dispatch] = useReducer(heatDraftReducer, serverLayout, newHeatDraft);
  useEffect(() => {
    if (loaded) dispatch({ type: 'load', layout: serverLayout });
  }, [loaded, serverLayout]);

  const lockedHeats = useMemo(() => new Set(heats.filter(h => h.locked).map(h => h.raceId)), [heats]);
  const raceIds = heats.map(h => h.raceId);
  const staged = draft.steps.length;
  const clashTotal = clashCount(draft.layout);
  const waiting = (h: RunOrderItemDto) => canMove && h.status === 'PENDING';

  const tryMove = (raceId: number, entryId: number, targetRaceId: number | null, targetPosition?: number) => {
    const why = refusal(draft.layout, lockedHeats, raceId, entryId, targetRaceId);
    if (why) {
      toast.error(why);
      return;
    }
    if (targetRaceId != null) {
      dispatch({ type: 'moveHeat', raceId, entryId, targetRaceId, allRounds });
    } else if (targetPosition != null) {
      dispatch({ type: 'moveGrid', raceId, entryId, targetPosition, allRounds });
    }
  };

  const toggleLock = (raceId: number, entryId: number | undefined, locked: boolean) => {
    if (staged > 0) {
      toast.error('Apply or discard the staged changes before changing a lock');
      return;
    }
    lock.mutate({ raceId, entryId, locked }, {
      onError: err => toast.error(getApiErrorMessage(err, 'The lock could not be changed')),
    });
  };

  const onBalance = () => {
    // A heat that has been called, is running or has finished cannot take changes, so Balance leaves it alone
    const frozen = new Set([...lockedHeats, ...heats.filter(h => h.status !== 'PENDING').map(h => h.raceId)]);
    const plan = planBalance(draft, raceIds, frozen, balanceMode, allRounds);
    setBalancing(false);
    if (plan.steps.length === 0) {
      toast.info('The heats are already balanced');
      return;
    }
    dispatch({ type: 'stage', layout: plan.layout, steps: plan.steps });
  };

  const onApply = () => {
    apply.mutate(draft.steps, {
      onSuccess: () => {
        toast.success(`${staged} ${staged === 1 ? 'change' : 'changes'} applied`);
        dispatch({ type: 'discard' });
      },
      onError: err => toast.error(getApiErrorMessage(err, 'The changes could not be applied; none were made')),
    });
  };

  if (!loaded) return <p className="text-sm text-muted-foreground">Loading…</p>;

  return (
    <div className="space-y-2">
      <div className="flex gap-3 overflow-x-auto pb-1">
        {heats.map(h => {
          const cards = draft.layout[h.raceId] ?? [];
          const clashes = heatClashes(cards);
          const clashing = new Set(Object.values(clashes).map(c => c.number)).size;
          const movable = waiting(h) && !h.locked;
          return (
            <section
              key={h.raceId}
              aria-label={`Board heat ${h.heatNumber}`}
              className={cn('w-64 shrink-0 space-y-1.5 rounded border bg-card p-2',
                h.locked && 'border-warning border-2',
                clashing > 0 && 'border-destructive',
                h.status !== 'PENDING' && 'bg-muted/50 opacity-80',
                dropTarget === h.raceId && 'outline outline-2 outline-primary')}
              onDragOver={movable ? ev => {
                if (!isEntryDrag(ev)) return;
                ev.preventDefault();
                setDropTarget(h.raceId);
              } : undefined}
              onDragLeave={ev => {
                if (ev.currentTarget.contains(ev.relatedTarget as Node | null)) return;
                setDropTarget(t => (t === h.raceId ? null : t));
              }}
              onDrop={movable ? ev => {
                ev.preventDefault();
                setDropTarget(null);
                const dragged = readEntryDrag(ev);
                if (dragged && dragged.raceId !== h.raceId && heats.some(x => x.raceId === dragged.raceId)) {
                  tryMove(dragged.raceId, dragged.entryId, h.raceId);
                }
              } : undefined}
            >
              <div className="flex items-center justify-between gap-2">
                <h4 className="text-sm font-semibold">
                  Heat {h.heatNumber}
                  <span className="ml-1.5 text-xs font-normal text-muted-foreground">
                    {cards.length} {h.status === 'PENDING' ? 'cars' : 'cars · called'}
                  </span>
                  {clashing > 0 && (
                    <span className="ml-1.5 text-xs font-normal text-destructive">
                      ⚠ {clashing} {clashing === 1 ? 'clash' : 'clashes'}
                    </span>
                  )}
                </h4>
                {canMove && h.status === 'PENDING' && (
                  <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    aria-label={`${h.locked ? 'Unlock' : 'Lock'} heat ${h.heatNumber}`}
                    aria-pressed={!!h.locked}
                    onClick={() => toggleLock(h.raceId, undefined, !h.locked)}
                  >
                    {h.locked ? '🔒 Unlock' : '🔓 Lock'}
                  </Button>
                )}
              </div>
              <ol className="space-y-1.5">
                {cards.map((d, pos) => {
                  const previous = previousText(d);
                  const clash = clashes[d.entryId];
                  return (
                    <li
                      key={d.entryId}
                      className={cn('relative rounded border px-2 py-1 text-sm',
                        d.locked && 'bg-warning/15', clash && 'border-destructive bg-destructive/10',
                        movable && !d.locked && 'cursor-grab')}
                      draggable={movable && !d.locked}
                      onDragStart={ev => startEntryDrag(ev, { raceId: h.raceId, entryId: d.entryId })}
                      onDragEnd={() => setDropTarget(null)}
                      onDragOver={movable ? ev => { if (isEntryDrag(ev)) ev.preventDefault(); } : undefined}
                      onDrop={movable ? ev => {
                        const dragged = readEntryDrag(ev);
                        if (!dragged || dragged.raceId !== h.raceId || dragged.entryId === d.entryId) return;
                        ev.preventDefault();
                        ev.stopPropagation();
                        setDropTarget(null);
                        tryMove(h.raceId, dragged.entryId, null, pos + 1);
                      } : undefined}
                    >
                      <span className="absolute right-2 top-1 font-semibold">{d.carNumber}</span>
                      <div className="pr-6 font-medium">
                        {d.racerName}
                        {clash && <span aria-label="transponder clash"> ⚠</span>}
                        {d.locked && <span aria-label="locked"> 🔒</span>}
                      </div>
                      <div className="text-xs text-muted-foreground">{previous ?? 'No earlier result'}</div>
                      {clash && (
                        <div className="text-xs text-destructive">
                          Same transponder ({clash.number}) as {clash.names.join(', ')} in this heat
                        </div>
                      )}
                      {canMove && h.status === 'PENDING' && (
                        <button
                          type="button"
                          className="text-xs underline-offset-2 hover:underline"
                          aria-label={`${d.locked ? 'Unlock' : 'Lock'} ${d.racerName}`}
                          aria-pressed={d.locked}
                          onClick={() => toggleLock(h.raceId, d.entryId, !d.locked)}
                        >
                          {d.locked ? 'Unlock driver' : 'Lock driver'}
                        </button>
                      )}
                    </li>
                  );
                })}
              </ol>
            </section>
          );
        })}
      </div>
      {canMove && balancing && (
        <div className="space-y-2 rounded border bg-card p-3 text-sm" aria-label="Balance heats">
          <p className="font-medium">Balance the heats that are not locked</p>
          <label className="flex items-center gap-2">
            <input type="radio" name="balance-mode" checked={balanceMode === 'SIZES'}
                   onChange={() => setBalanceMode('SIZES')} />
            Even up heat sizes only (fewest moves)
          </label>
          <label className="flex items-center gap-2">
            <input type="radio" name="balance-mode" checked={balanceMode === 'RESULTS'}
                   onChange={() => setBalanceMode('RESULTS')} />
            Spread by earlier results (fastest best lap across the heats, snake order)
          </label>
          <p className="text-xs text-muted-foreground">
            Locked drivers and heats stay put; a driver with no earlier result goes last. This only stages the
            changes: you can undo them, drag cards or discard before Apply.
          </p>
          <div className="flex gap-2">
            <Button type="button" size="sm" variant="outline" onClick={() => setBalancing(false)}>Cancel</Button>
            <Button type="button" size="sm" onClick={onBalance}>Stage the changes</Button>
          </div>
        </div>
      )}
      {canMove && (
        <div
          className="flex flex-wrap items-center gap-2 rounded border bg-card p-2 text-sm"
          aria-label="Draft changes"
        >
          <span>
            {staged === 0 ? 'No changes staged' : `${staged} ${staged === 1 ? 'change' : 'changes'} staged`}
            {staged > 0 && (
              <span className="ml-2 text-muted-foreground">
                Heat sizes {sizes(draft.base, raceIds)} → {sizes(draft.layout, raceIds)}
              </span>
            )}
            {clashTotal > 0 && (
              <span className="ml-2 text-destructive">
                ⚠ {clashTotal} {clashTotal === 1 ? 'driver shares' : 'drivers share'} a transponder with a heat-mate
              </span>
            )}
          </span>
          <span className="ml-auto flex gap-1.5">
            <Button type="button" size="sm" variant="outline" aria-expanded={balancing}
                    onClick={() => setBalancing(b => !b)}>Balance…</Button>
            <Button type="button" size="sm" variant="outline" disabled={draft.past.length === 0}
                    onClick={() => dispatch({ type: 'undo' })}>↶ Undo</Button>
            <Button type="button" size="sm" variant="outline" disabled={draft.future.length === 0}
                    onClick={() => dispatch({ type: 'redo' })}>↷ Redo</Button>
            <Button type="button" size="sm" variant="outline" disabled={staged === 0}
                    onClick={() => dispatch({ type: 'discard' })}>Discard</Button>
            <Button type="button" size="sm" disabled={staged === 0 || apply.isPending} onClick={onApply}>
              Apply changes
            </Button>
          </span>
        </div>
      )}
      <p className="text-xs text-muted-foreground">
        Drag a card to another heat, or onto another card to take its grid place. Nothing changes until you press
        Apply. A locked driver or heat is left as it is.
      </p>
    </div>
  );
}
