import { useState } from 'react';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { roundName } from '@/lib/format';
import type { RunOrderItemDto } from '@/lib/raceControlApi';

type Props = {
  /** The race to run later. */
  race: RunOrderItemDto;
  /** The event's whole run order; the races after `race` that have not been called are offered. */
  runOrder: RunOrderItemDto[];
  /** True when the race has started, so it is restarted from scratch before it moves. */
  restartFirst: boolean;
  open: boolean;
  busy: boolean;
  onOpenChange: (open: boolean) => void;
  onConfirm: (afterRaceId: number) => void;
};

function raceName(item: RunOrderItemDto) {
  return `${roundName(item, true)} • ${item.className} • Heat ${item.heatNumber}`;
}

/** Asks which later race a heat should run after, so drivers have time to recharge (#838). */
export function RunLaterDialog({ race, runOrder, restartFirst, open, busy, onOpenChange, onConfirm }: Props) {
  const [afterRaceId, setAfterRaceId] = useState('');

  // Start empty each time the dialog opens (adjusting state while rendering rather than in an effect)
  const [wasOpen, setWasOpen] = useState(open);
  if (open !== wasOpen) {
    setWasOpen(open);
    if (open) setAfterRaceId('');
  }

  const index = runOrder.findIndex((r) => r.raceId === race.raceId);
  const candidates = runOrder.slice(index + 1).filter((r) => r.status === 'PENDING');

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Run {raceName(race)} later</DialogTitle>
          <DialogDescription>
            {restartFirst
              ? 'The race is restarted from scratch (its timing and any saved result are cleared), then runs after the race you pick.'
              : 'The race runs straight after the race you pick. Its grid and car numbers stay as they are.'}
          </DialogDescription>
        </DialogHeader>
        {candidates.length === 0 ? (
          <p className="text-sm text-muted-foreground">There is no later race to run it after.</p>
        ) : (
          <div className="space-y-2">
            <Label htmlFor="run-after">Run it after</Label>
            <Select value={afterRaceId} onValueChange={setAfterRaceId}>
              <SelectTrigger id="run-after">
                <SelectValue placeholder="Select a race…" />
              </SelectTrigger>
              <SelectContent>
                {candidates.map((r) => (
                  <SelectItem key={r.raceId} value={String(r.raceId)}>
                    {raceName(r)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        )}
        <DialogFooter>
          <Button type="button" variant="ghost" onClick={() => onOpenChange(false)} disabled={busy}>
            Cancel
          </Button>
          <Button type="button" variant={restartFirst ? 'destructive' : 'default'} onClick={() => onConfirm(Number(afterRaceId))} disabled={!afterRaceId || busy}>
            {busy ? 'Moving…' : restartFirst ? 'Restart and run later' : 'Run later'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
