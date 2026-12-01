import { useEffect } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/form';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { fmtMs } from '@/lib/format';
import type { LapReviewCarDto, LapReviewLapDto } from '@/lib/raceControlApi';

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  car: LapReviewCarDto | null;
  lap: LapReviewLapDto | null;
  /** The heat's round is locked by a later round. Only an admin may go on, which needs the acknowledgement. */
  roundLocked: boolean;
  canUnlock: boolean;
  isPending: boolean;
  onSubmit: (req: { entryId: number; lapNumber: number; firstPartMs: number; reason: string; unlockEarlierRound: boolean }) => void;
};

/** Where the middle of a lap falls, in milliseconds, which is where a split starts. */
function halfway(lap: LapReviewLapDto): number {
  return lap.suggestedFirstPartMs ?? Math.max(1, Math.floor(lap.timeMs / 2));
}

/**
 * Splits one long lap in two (#956). The first new lap starts at the suggested time, or halfway, and the official
 * moves it with the slider or types the time in seconds. The two new laps and what changes are shown before saving.
 */
export function SplitLapDialog({ open, onOpenChange, car, lap, roundLocked, canUnlock, isPending, onSubmit }: Props) {
  const schema = z.object({
    firstPartSeconds: z.coerce.number().positive('Enter a time inside the lap'),
    reason: z.string().max(500),
    acknowledge: z.boolean(),
  }).superRefine((v, ctx) => {
    if (lap && v.firstPartSeconds * 1000 >= lap.timeMs) {
      ctx.addIssue({ code: 'custom', path: ['firstPartSeconds'], message: 'The split must be before the end of the lap' });
    }
    if (roundLocked && !v.acknowledge) {
      ctx.addIssue({ code: 'custom', path: ['acknowledge'], message: 'Tick to confirm you are changing an earlier round' });
    }
  });
  type FormValues = z.output<typeof schema>;
  type FormInput = z.input<typeof schema>;

  const form = useForm<FormInput, unknown, FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { firstPartSeconds: 0, reason: '', acknowledge: false },
  });
  const { reset, setValue, control } = form;

  useEffect(() => {
    if (open && lap) reset({ firstPartSeconds: halfway(lap) / 1000, reason: '', acknowledge: false });
  }, [open, lap, reset]);

  const seconds = Number(useWatch({ control, name: 'firstPartSeconds' })) || 0;
  const firstMs = Math.round(seconds * 1000);
  const secondMs = lap ? lap.timeMs - firstMs : 0;
  const valid = lap != null && firstMs > 0 && secondMs > 0;

  if (!car || !lap) return null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Split lap {lap.displayNumber} for {car.carNumber ? `#${car.carNumber} ` : ''}{car.driverName}</DialogTitle>
          <DialogDescription>
            Lap {lap.displayNumber} took {fmtMs(lap.timeMs)}. Splitting it adds a lap the decoder missed. The car's total
            time stays the same, and the two new laps are marked as estimates and do not count for best lap.
          </DialogDescription>
        </DialogHeader>
        <Form {...form}>
          <form
            className="flex flex-col gap-4"
            onSubmit={form.handleSubmit((v) =>
              onSubmit({
                entryId: car.entryId,
                lapNumber: lap.lapNumber,
                firstPartMs: Math.round(v.firstPartSeconds * 1000),
                reason: v.reason,
                unlockEarlierRound: roundLocked,
              }),
            )}
          >
            <div className="rounded-md bg-muted p-3">
              <div className="flex h-9 overflow-hidden rounded text-xs" aria-hidden="true">
                <div className="flex items-center justify-center bg-info/30" style={{ width: `${valid ? (firstMs / lap.timeMs) * 100 : 50}%` }}>
                  Lap A · {fmtMs(firstMs)}
                </div>
                <div className="flex flex-1 items-center justify-center bg-success/30">Lap B · {fmtMs(secondMs)}</div>
              </div>
              <input
                type="range"
                className="mt-3 w-full"
                aria-label="Move the split time"
                min={1}
                max={Math.max(2, lap.timeMs - 1)}
                value={Math.min(Math.max(firstMs, 1), Math.max(2, lap.timeMs - 1))}
                onChange={(e) => setValue('firstPartSeconds', Number(e.target.value) / 1000, { shouldValidate: true })}
              />
              <p className="mt-1 text-xs text-muted-foreground">Starts at the suggestion or halfway. Move it if the car pitted or crashed.</p>
            </div>
            <FormField
              control={form.control}
              name="firstPartSeconds"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Length of the first new lap, in seconds</FormLabel>
                  <FormControl>
                    <Input type="number" step="0.001" inputMode="decimal" {...field} value={field.value as number} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
            <FormField
              control={form.control}
              name="reason"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Reason (saved in the audit log)</FormLabel>
                  <FormControl><Input {...field} placeholder="For example: decoder missed the car, marshal confirmed" /></FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
            <p className="text-sm">
              Laps {car.lapCount} → {car.lapCount + 1}. The result, positions, championship points and anything sent to RaceHub are worked out again.
            </p>
            {car.marshalLapsAfterFinish !== 0 && (
              <p className="rounded-md border border-warning/40 bg-warning/10 p-2 text-sm">
                A marshal has already added {car.marshalLapsAfterFinish} lap{Math.abs(car.marshalLapsAfterFinish) === 1 ? '' : 's'} to this car
                since the heat finished. If that was for the same missed crossing, splitting this lap would count it twice.
              </p>
            )}
            {roundLocked && (
              <FormField
                control={form.control}
                name="acknowledge"
                render={({ field }) => (
                  <FormItem>
                    <label className="flex items-start gap-2 text-sm text-warning">
                      <input type="checkbox" className="mt-1" checked={field.value} onChange={(e) => field.onChange(e.target.checked)} disabled={!canUnlock} />
                      <span>
                        A later round has already started, so this round is locked. {canUnlock
                          ? 'Heats of that round that have not started are set up again from the corrected result; started ones are left alone.'
                          : 'Only an admin can change it.'}
                      </span>
                    </label>
                    <FormMessage />
                  </FormItem>
                )}
              />
            )}
            <DialogFooter>
              <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
              <Button type="submit" disabled={isPending || !valid || (roundLocked && !canUnlock)}>
                {isPending ? 'Splitting…' : 'Split lap'}
              </Button>
            </DialogFooter>
          </form>
        </Form>
      </DialogContent>
    </Dialog>
  );
}
