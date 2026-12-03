import { toast } from 'sonner';
import { Minus, Plus } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { useMarshalLap } from '@/hooks/race-control/useMarshalLap';
import { getApiErrorMessage } from '@/lib/errors';

type Props = {
  raceId: number;
  entryId: number;
  driverName: string;
  /** The car's lap count, shown between the buttons. */
  laps: number;
};

/**
 * The Laps cell of a live row with a marshal lap button either side (experiment "Marshal laps"): one press adds or
 * takes off a lap, with a toast whose Undo gives the opposite adjustment. Shown to the race director and admins
 * while a race runs or is stopped; the server records who made each adjustment.
 */
export function MarshalLapStepper({ raceId, entryId, driverName, laps }: Props) {
  const adjust = useMarshalLap(raceId);

  function press(lapDelta: 1 | -1) {
    adjust.mutate({ entryId, lapDelta }, {
      onSuccess: () => {
        const toastId = toast.success(`${lapDelta > 0 ? 'Added a lap to' : 'Took a lap off'} ${driverName}`, {
          action: {
            label: 'Undo',
            onClick: () => {
              toast.dismiss(toastId);
              adjust.mutate({ entryId, lapDelta: lapDelta > 0 ? -1 : 1 }, {
                onError: (e) => toast.error(getApiErrorMessage(e, 'The lap could not be put back. Try again.')),
              });
            },
          },
        });
      },
      onError: (e) => toast.error(getApiErrorMessage(e, 'The lap could not be changed. Try again.')),
    });
  }

  return (
    <span className="inline-flex items-center justify-end gap-1">
      <Button
        variant="ghost"
        size="icon-sm"
        aria-label={`Take a lap off ${driverName}`}
        disabled={adjust.isPending || laps <= 0}
        onClick={() => press(-1)}
      >
        <Minus className="h-3 w-3" />
      </Button>
      <span className="w-6 text-center">{laps}</span>
      <Button
        variant="ghost"
        size="icon-sm"
        aria-label={`Add a lap to ${driverName}`}
        disabled={adjust.isPending}
        onClick={() => press(1)}
      >
        <Plus className="h-3 w-3" />
      </Button>
    </span>
  );
}
