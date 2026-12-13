import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { QueryError } from '@/components/QueryError';
import { useLapReview } from '@/hooks/race-control/useLapReview';
import { useRoles } from '@/hooks/useRoles';
import { fmtMs } from '@/lib/format';
import { getApiErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import type { LapReviewCarDto, LapReviewLapDto } from '@/lib/raceControlApi';
import { useConfirm } from '@/components/ConfirmDialog';
import { SplitLapDialog } from './dialogs/SplitLapDialog';

/**
 * The laps of a finished heat, with the laps the decoder probably missed highlighted and a Split button to fix one
 * (#956). Reached from the heat's result in race control. Race director and admin only: the server refuses anyone
 * else. Default export because it is a lazily routed page.
 */
export default function LapReviewPage() {
  const { eventId, raceId: raceIdParam } = useParams<{ eventId: string; raceId: string }>();
  const raceId = Number(raceIdParam);
  const { isAdmin } = useRoles();
  const review = useLapReview(raceId);
  const { confirm, dialog } = useConfirm();
  const [target, setTarget] = useState<{ car: LapReviewCarDto; lap: LapReviewLapDto } | null>(null);

  if (review.isError) {
    return <QueryError variant="page" message="Could not load the laps of this heat." onRetry={review.refetch} />;
  }
  if (!review.data) {
    return <p className="p-4 text-sm text-muted-foreground">Loading laps…</p>;
  }
  const data = review.data;
  // Cars with a lap to look at come first, so the official does not scroll for them
  const needsLook = (car: LapReviewCarDto) => car.laps.some((l) => l.flagged || l.shortLap);
  const cars = [...data.cars].sort((a, b) => Number(needsLook(b)) - Number(needsLook(a)));

  async function takeOffLap(car: LapReviewCarDto) {
    const ok = await confirm({
      title: `Take one lap off ${car.driverName}?`,
      description: 'Their total time stays the same. It is logged as a marshal lap of -1 and the result is worked out again.',
      confirmLabel: 'Take off a lap',
      destructive: true,
    });
    if (!ok) return;
    review.takeOffLap.mutate(car.entryId, {
      onSuccess: () => toast.success('A lap was taken off. The result has been worked out again.'),
      onError: (err) => toast.error(getApiErrorMessage(err, 'Could not take the lap off, try again.')),
    });
  }

  return (
    <div className="mx-auto flex max-w-5xl flex-col gap-4 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className="text-xs text-muted-foreground">Lap review</p>
          <h1 className="text-xl font-semibold">{data.raceLabel}</h1>
        </div>
        <Button variant="outline" size="sm" asChild>
          <Link to={`/race-control/event/${eventId}`}>Back to race control</Link>
        </Button>
      </div>

      {data.roundLocked ? (
        <div className="rounded-md border border-warning/40 bg-warning/10 p-3 text-sm">
          A later round has started, so this round is locked.
          {isAdmin ? ' You can still split a lap as an admin; heats of the later round that have not started are set up again from the corrected result.' : ' Only an admin can split a lap here.'}
        </div>
      ) : data.candidateCount > 0 ? (
        <div className="rounded-md border border-warning/40 bg-warning/10 p-3 text-sm">
          <strong>
            {data.candidateCount === 1 ? '1 lap may have been missed.' : `${data.candidateCount} laps may have been missed.`}
          </strong>{' '}
          A highlighted lap is about twice the car's usual lap while the other cars ran normally. Press Split on it to add the missing lap.
        </div>
      ) : (
        <div className="rounded-md bg-muted p-3 text-sm">
          No lap looks missed. You can still split any lap if a marshal saw a car pass that the decoder did not.
        </div>
      )}

      {data.shortLapCount > 0 && (
        <div className="rounded-md border border-warning/40 bg-warning/10 p-3 text-sm">
          <strong>
            {data.shortLapCount === 1 ? '1 lap is much shorter than usual.' : `${data.shortLapCount} laps are much shorter than usual.`}
          </strong>{' '}
          A short lap and the one after it that together make a normal lap are probably one crossing counted twice, for
          example a hand tap and the decoder. Press Take off a lap on it to remove the extra lap.
        </div>
      )}

      {cars.map((car) => (
        <Card key={car.entryId} className="p-4">
          <h2 className="mb-2 text-base font-semibold">
            {car.carNumber ? `#${car.carNumber} · ` : ''}{car.driverName}
            <span className="ml-2 text-sm font-normal text-muted-foreground">{car.lapCount} laps · best {fmtMs(car.bestLapMs)}</span>
          </h2>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-16">Lap</TableHead>
                <TableHead className="w-32">Time</TableHead>
                <TableHead>Note</TableHead>
                <TableHead className="w-28 text-right" />
              </TableRow>
            </TableHeader>
            <TableBody>
              {car.laps.map((lap) => (
                <TableRow key={lap.displayNumber} className={cn((lap.flagged || lap.shortLap) && 'bg-warning/15')}>
                  <TableCell className="font-medium">{lap.displayNumber}</TableCell>
                  <TableCell className={cn((lap.flagged || lap.shortLap) && 'font-semibold')}>{fmtMs(lap.timeMs)}</TableCell>
                  <TableCell className="text-sm">
                    {lap.flagged && lap.suggestedFirstPartMs != null && (
                      <span className="text-warning">
                        Likely missed lap · usual lap {fmtMs(lap.medianMs)} · suggest splitting at {fmtMs(lap.suggestedFirstPartMs)}
                      </span>
                    )}
                    {lap.shortLap && (
                      <span className="text-warning">
                        Much shorter than usual ({fmtMs(lap.medianMs)}). With the next lap it makes {fmtMs(lap.combinedMs)}:
                        probably one lap counted twice.
                      </span>
                    )}
                    {lap.estimated && <Badge variant="outline">Split, part {lap.part}: estimated time</Badge>}
                  </TableCell>
                  <TableCell className="text-right">
                    {lap.shortLap && car.laps.find((l) => l.shortLap) === lap && (
                      <Button
                        size="sm"
                        className="mr-1"
                        disabled={review.takeOffLap.isPending || data.roundLocked}
                        title={data.roundLocked ? 'A later round has started, so this round is locked' : undefined}
                        onClick={() => takeOffLap(car)}
                      >
                        Take off a lap
                      </Button>
                    )}
                    {lap.canSplit && (
                      <Button size="sm" variant={lap.flagged ? 'default' : 'outline'} onClick={() => setTarget({ car, lap })}>
                        Split…
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      ))}

      <SplitLapDialog
        open={target != null}
        onOpenChange={(open) => { if (!open) setTarget(null); }}
        car={target?.car ?? null}
        lap={target?.lap ?? null}
        roundLocked={data.roundLocked}
        canUnlock={isAdmin}
        isPending={review.split.isPending}
        onSubmit={(req) =>
          review.split.mutate(req, {
            onSuccess: () => {
              toast.success('Lap split. The result has been worked out again.');
              setTarget(null);
            },
            onError: (err) => toast.error(getApiErrorMessage(err, 'Could not split the lap, try again.')),
          })
        }
      />
      {dialog}
    </div>
  );
}
