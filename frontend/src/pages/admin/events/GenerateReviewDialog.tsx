import { useEffect, useState } from 'react';

import { QueryError } from '@/components/QueryError';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from '@/components/ui/dialog';
import { useGeneratePreview } from '@/hooks/admin/useAdminDayPlan';
import { cn } from '@/lib/utils';
import { getApiErrorData } from '@/lib/errors';
import { formatSummary } from '@/lib/formatSummary';
import { isEntryDrag, readEntryDrag, startEntryDrag } from '@/lib/dragEntry';
import type { DayPlanDayDto, GeneratePreviewDto, HeatLineupDto, RaceFormatConfig } from '@/lib/adminApi';
import { formatMinute, layoutDay, spanLabel } from './dayPlanTimes';

interface Props {
  eventId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The saved plan, whose spans carry the ids the preview answers by. */
  days: DayPlanDayDto[];
  eventClasses: { id: number; name: string }[];
  maxCars: number | null;
  /** The saved format of each class, by event class id, to say how each will run. */
  classFormats: Record<number, RaceFormatConfig>;
  legsEveryFinal: boolean;
  /**
   * Called when the official confirms; `replace` is true when a run order already exists, and `heatLineups` holds the
   * groups whose heats they rearranged (empty when they changed nothing).
   */
  onConfirm: (replace: boolean, heatLineups: HeatLineupDto[]) => void;
  pending: boolean;
}

const CHECK_TEXT: Record<GeneratePreviewDto['checks'][number]['kind'], (names: string) => string> = {
  EMPTY_GROUP: () => 'A group has no class, so it makes no heats.',
  NOTHING_TO_GENERATE: () => 'No practice or qualifying span has a confirmed driver, so there are no heats to make.',
  NO_ENTRIES: names => `${names} ${names.includes(',') ? 'have' : 'has'} no confirmed driver, so no heats are made.`,
  SMALL_HEAT: names => `${names} has a heat with very few cars. That may be all the class has entered.`,
};

/**
 * The review before heats are made (#885): for each span of the saved plan, the heats dealt for each class group and
 * what is worth a look, with Generate (or Replace when a run order exists) at the foot. Nothing is made until the
 * official confirms. Fetches the preview each time it opens. A driver can be dragged to another heat of their group (or
 * moved with the Move to… box, which works without a mouse); the confirmed line-ups go back to be made as arranged.
 */
export function GenerateReviewDialog({ eventId, open, onOpenChange, days, eventClasses, maxCars, classFormats, legsEveryFinal, onConfirm, pending }: Props) {
  const preview = useGeneratePreview(eventId);
  const { mutate } = preview;
  const data = preview.data;
  useEffect(() => {
    if (open) mutate(maxCars);
  }, [open, maxCars, mutate]);

  // Heats the official has rearranged, as entry ids by heat, keyed by span and group; a group left alone is not here
  // and the preview they were made from, so a fresh preview (the dialog opened again) starts from the dealt heats
  const [rearranged, setRearranged] = useState<{ source: unknown; heats: Record<string, number[][]> }>({ source: null, heats: {} });
  const arranged = rearranged.source === data ? rearranged.heats : {};
  const [dropTarget, setDropTarget] = useState<string | null>(null);

  const groupKey = (spanId: number, eventClassId: number | null) => `${spanId}:${eventClassId}`;
  const moveDriver = (key: string, current: number[][], entryId: number, to: number) => {
    if (current[to] === undefined || current[to].includes(entryId)) return;
    setRearranged({
      source: data,
      heats: { ...arranged, [key]: current.map((heat, i) => (i === to ? [...heat, entryId] : heat.filter(id => id !== entryId))) },
    });
  };
  const lineups: HeatLineupDto[] = (data?.spans ?? []).flatMap(item => item.groups.flatMap(group => {
    const heats = group.eventClassId === null ? undefined : arranged[groupKey(item.spanId, group.eventClassId)];
    return heats && group.eventClassId !== null ? [{ spanId: item.spanId, eventClassId: group.eventClassId, heats }] : [];
  }));

  const nameOf = (id: number) => eventClasses.find(c => c.id === id)?.name ?? `Class ${id}`;
  const names = (ids: number[]) => ids.map(nameOf).join(', ');
  const spanOf = (spanId: number | null) => {
    for (const [dayIndex, day] of days.entries()) {
      const layout = layoutDay(day);
      for (const [i, span] of day.spans.entries()) {
        if (span.id === spanId) return { span, dayIndex, start: layout.spans[i].start };
      }
    }
    return null;
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Review the heats</DialogTitle>
          <DialogDescription>
            This is what will be made from the saved plan. Nothing is made until you confirm.
          </DialogDescription>
        </DialogHeader>

        {preview.isPending && <p className="text-sm text-muted-foreground">Working out the heats…</p>}
        {preview.isError && <QueryError message={getApiErrorData(preview.error)?.detail ?? 'Could not work out the heats.'} onRetry={() => mutate(maxCars)} />}

        {data && (
          <div className="space-y-3">
            <ul className="space-y-1 text-sm" aria-label="How each class will run">
              {eventClasses.filter(c => classFormats[c.id]).map(c => (
                <li key={c.id}><span className="font-medium">{c.name}:</span> {formatSummary(classFormats[c.id], legsEveryFinal)}</li>
              ))}
            </ul>
            {data.checks.length > 0 && (
              <Alert>
                <AlertDescription>
                  <ul className="list-disc pl-4 space-y-1">
                    {data.checks.map((check, i) => {
                      const where = spanOf(check.spanId);
                      return (
                        <li key={i}>
                          {where ? `${spanLabel(where.span)}: ` : ''}{CHECK_TEXT[check.kind](names(check.eventClassIds))}
                        </li>
                      );
                    })}
                  </ul>
                </AlertDescription>
              </Alert>
            )}
            {data.runOrderExists && (
              <Alert>
                <AlertDescription>
                  The event already has a run order. Replacing it throws away the heats and finals and makes them again,
                  which only works while no race has been called or started.
                </AlertDescription>
              </Alert>
            )}
            {data.spans.length === 0 && (
              <p className="text-sm text-muted-foreground">No span of the plan makes heats or finals yet.</p>
            )}
            {data.spans.map(item => {
              const where = spanOf(item.spanId);
              return (
                <div key={item.spanId} className="rounded-md border p-3 space-y-2">
                  <div className="text-sm font-medium">
                    {where ? `${spanLabel(where.span)} · day ${where.dayIndex + 1}, from ${formatMinute(where.start)}` : 'Span'}
                  </div>
                  {item.groups.map((group, i) => (
                    <div key={i} className="text-sm">
                      <div className="font-medium">{names(group.eventClassIds) || 'No classes'}</div>
                      {group.heatSizes.length === 0 ? (
                        <div className="text-muted-foreground">Empty finals; grids are filled after qualifying.</div>
                      ) : (
                        <GroupHeats
                          group={group} gkey={groupKey(item.spanId, group.eventClassId)} arranged={arranged}
                          dropTarget={dropTarget} setDropTarget={setDropTarget} onMove={moveDriver} />
                      )}
                    </div>
                  ))}
                </div>
              );
            })}
          </div>
        )}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <Button
            variant={data?.runOrderExists ? 'destructive' : 'default'}
            disabled={!data || pending || data.spans.length === 0 || data.checks.some(c => c.kind === 'NOTHING_TO_GENERATE')}
            onClick={() => onConfirm(!!data?.runOrderExists, lineups)}
          >
            {data?.runOrderExists ? 'Replace the run order' : 'Generate heats and finals'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

type Group = GeneratePreviewDto['spans'][number]['groups'][number];

interface GroupHeatsProps {
  group: Group;
  gkey: string;
  arranged: Record<string, number[][]>;
  dropTarget: string | null;
  setDropTarget: (target: string | null) => void;
  onMove: (key: string, current: number[][], entryId: number, to: number) => void;
}

/**
 * One group's heats on the review screen, each a box listing its drivers in car order. A driver is dragged onto
 * another heat's box of the same group (the drag carries the entry id, so a driver from another group is ignored), or
 * moved with the Move to… box. A heat emptied this way is left out when the heats are made.
 */
function GroupHeats({ group, gkey, arranged, dropTarget, setDropTarget, onMove }: GroupHeatsProps) {
  const byId = new Map(group.heats.flat().map(d => [d.entryId, d.name]));
  const heats = arranged[gkey] ?? group.heats.map(heat => heat.map(d => d.entryId));
  return (
    <div>
      <div className="text-muted-foreground">
        {group.rounds} {group.rounds === 1 ? 'round' : 'rounds'} of {heats.length} {heats.length === 1 ? 'heat' : 'heats'}.
        Drag a driver to another heat to move them.
      </div>
      <div className="mt-1 grid gap-2 sm:grid-cols-2">
        {heats.map((heat, h) => {
          const target = `${gkey}:${h}`;
          return (
            <div
              key={h}
              data-testid="review-heat"
              className={cn('rounded border p-2', dropTarget === target && 'outline outline-2 outline-primary')}
              onDragOver={ev => {
                if (!isEntryDrag(ev)) return;
                ev.preventDefault();
                setDropTarget(target);
              }}
              onDragLeave={() => setDropTarget(null)}
              onDrop={ev => {
                ev.preventDefault();
                setDropTarget(null);
                const dragged = readEntryDrag(ev);
                // Only a driver of this group: the drag carries the entry id, and a stale or foreign one is ignored
                if (dragged && byId.has(dragged.entryId)) onMove(gkey, heats, dragged.entryId, h);
              }}
            >
              <div className="text-xs font-medium">
                Heat {h + 1} · {heat.length} {heat.length === 1 ? 'car' : 'cars'}
                {heat.length === 0 && <span className="text-muted-foreground"> (left out)</span>}
              </div>
              <ol className="mt-1 space-y-0.5">
                {heat.map((entryId, i) => (
                  <li
                    key={entryId}
                    className="flex cursor-grab items-center justify-between gap-2"
                    draggable
                    onDragStart={ev => startEntryDrag(ev, { raceId: h, entryId })}
                    onDragEnd={() => setDropTarget(null)}
                  >
                    <span>{i + 1}. {byId.get(entryId)}</span>
                    <select
                      aria-label={`Move ${byId.get(entryId)} to`}
                      className="rounded border bg-background px-1 py-0.5 text-xs"
                      value=""
                      onChange={ev => {
                        if (ev.target.value !== '') onMove(gkey, heats, entryId, Number(ev.target.value));
                      }}
                    >
                      <option value="">Move to…</option>
                      {heats.map((_, to) => to !== h && <option key={to} value={to}>Heat {to + 1}</option>)}
                    </select>
                  </li>
                ))}
              </ol>
            </div>
          );
        })}
      </div>
    </div>
  );
}
