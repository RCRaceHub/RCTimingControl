import { useEffect } from 'react';

import { QueryError } from '@/components/QueryError';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from '@/components/ui/dialog';
import { useGeneratePreview } from '@/hooks/admin/useAdminDayPlan';
import { getApiErrorData } from '@/lib/errors';
import type { DayPlanDayDto, GeneratePreviewDto } from '@/lib/adminApi';
import { formatMinute, layoutDay, spanLabel } from './dayPlanTimes';

interface Props {
  eventId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The saved plan, whose spans carry the ids the preview answers by. */
  days: DayPlanDayDto[];
  eventClasses: { id: number; name: string }[];
  maxCars: number | null;
  /** Called when the official confirms; `replace` is true when a run order already exists. */
  onConfirm: (replace: boolean) => void;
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
 * official confirms. Fetches the preview each time it opens.
 */
export function GenerateReviewDialog({ eventId, open, onOpenChange, days, eventClasses, maxCars, onConfirm, pending }: Props) {
  const preview = useGeneratePreview(eventId);
  const { mutate } = preview;
  useEffect(() => {
    if (open) mutate(maxCars);
  }, [open, maxCars, mutate]);

  const nameOf = (id: number) => eventClasses.find(c => c.id === id)?.name ?? `Class ${id}`;
  const names = (ids: number[]) => ids.map(nameOf).join(', ');
  const data = preview.data;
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
                        <div className="text-muted-foreground">
                          {group.rounds} {group.rounds === 1 ? 'round' : 'rounds'} of {group.heatSizes.length}{' '}
                          {group.heatSizes.length === 1 ? 'heat' : 'heats'}
                          {': '}{group.heatSizes.map((n, h) => `heat ${h + 1}, ${n} ${n === 1 ? 'car' : 'cars'}`).join('; ')}
                        </div>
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
            onClick={() => onConfirm(!!data?.runOrderExists)}
          >
            {data?.runOrderExists ? 'Replace the run order' : 'Generate heats and finals'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
