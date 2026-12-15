import { useState } from 'react';
import { useQuery, useMutation } from '@tanstack/react-query';
import { toast } from 'sonner';
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogFooter,
} from '@/components/ui/dialog';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { getApiErrorMessage } from '@/lib/errors';
import { getRaceEntries, linkUnknownTransponder } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import { TransponderHintList } from '@/pages/race-control/panels/TransponderHints';

type Props = {
  transponderNumber: string;
  raceId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onLinked: (lapsCredited: number, entryId: number) => void;
  /** Entries that have crossed the line in this race, so the dialog can offer the ones that have not (#1035). */
  crossedEntryIds?: number[];
};

const label = (entry: { carNumber: string | null; racerName: string }) =>
  `Car ${entry.carNumber ?? '—'} — ${entry.racerName}`;

export function UnknownTransponderLinkDialog({
  transponderNumber,
  raceId,
  open,
  onOpenChange,
  onLinked,
  crossedEntryIds = [],
}: Props) {
  const [selectedEntryId, setSelectedEntryId] = useState<string>('');

  // Reset the selection each time the dialog opens (adjusting state while rendering rather than in an effect)
  const [wasOpen, setWasOpen] = useState(open);
  if (open !== wasOpen) {
    setWasOpen(open);
    if (open) setSelectedEntryId('');
  }

  const { data: entries = [], isLoading: entriesLoading } = useQuery({
    queryKey: raceControlQueryKeys.raceEntries(raceId),
    queryFn: () => getRaceEntries(raceId),
    enabled: open && raceId > 0,
  });

  // The unknown car is usually one that has not crossed the line yet, in grid order
  const possibleCars = entries.filter((entry) => !crossedEntryIds.includes(entry.entryId));

  const linkMutation = useMutation({
    mutationFn: (entryId: number) =>
      linkUnknownTransponder(raceId, transponderNumber, entryId),
    onSuccess: (result, entryId) => {
      toast.success(
        `Transponder linked. ${result.lapsCredited} lap(s) credited retroactively.`
      );
      onLinked(result.lapsCredited, entryId);
      onOpenChange(false);
    },
    onError: (error: Error) => {
      toast.error(getApiErrorMessage(error, 'Failed to link transponder. Check your connection and try again.'));
    },
  });

  function handleSubmit() {
    if (!selectedEntryId) return;
    linkMutation.mutate(Number(selectedEntryId));
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Link Unknown Transponder</DialogTitle>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor="transponder-id">Transponder ID</Label>
            <Input
              id="transponder-id"
              value={transponderNumber}
              readOnly
              className="font-mono text-sm"
            />
          </div>

          <TransponderHintList
            raceId={raceId}
            transponderNumber={transponderNumber}
            selectedEntryId={selectedEntryId}
            onPick={setSelectedEntryId}
          />

          {possibleCars.length > 0 && possibleCars.length < entries.length && (
            <div className="space-y-1" data-testid="possible-cars">
              <Label>Possible cars (not seen yet)</Label>
              <div className="flex flex-wrap gap-1">
                {possibleCars.map((entry) => (
                  <Button
                    key={entry.entryId}
                    type="button"
                    size="sm"
                    variant={selectedEntryId === String(entry.entryId) ? 'default' : 'outline'}
                    className="pointer-coarse:min-h-11"
                    onClick={() => setSelectedEntryId(String(entry.entryId))}
                  >
                    {label(entry)}
                  </Button>
                ))}
              </div>
            </div>
          )}

          <div className="space-y-2">
            <Label htmlFor="entry-select">Link to entry</Label>
            <Select
              value={selectedEntryId}
              onValueChange={setSelectedEntryId}
              disabled={entriesLoading}
            >
              <SelectTrigger id="entry-select">
                <SelectValue placeholder="Select entry…" />
              </SelectTrigger>
              <SelectContent>
                {entries.map((entry) => (
                  <SelectItem key={entry.entryId} value={String(entry.entryId)}>
                    {label(entry)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>

        <DialogFooter>
          <Button
            type="button"
            variant="ghost"
            onClick={() => onOpenChange(false)}
            disabled={linkMutation.isPending}
          >
            Keep monitoring
          </Button>
          <Button
            type="button"
            onClick={handleSubmit}
            disabled={!selectedEntryId || linkMutation.isPending}
          >
            {linkMutation.isPending ? 'Linking…' : 'Link Entry'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
