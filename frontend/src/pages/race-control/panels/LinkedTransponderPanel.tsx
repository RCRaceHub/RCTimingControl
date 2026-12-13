import { useState } from 'react';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { useConfirm } from '@/components/ConfirmDialog';
import { QueryError } from '@/components/QueryError';
import { useQuery } from '@tanstack/react-query';
import { getRaceEntries, type LinkedTransponderDto } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import { useLinkedTransponders } from '@/hooks/race-control/useLinkedTransponders';

type Props = {
  raceId: number;
};

type Picker = { kind: 'change'; link: LinkedTransponderDto } | { kind: 'swap' } | null;

/**
 * "Linked this race" (#1034): the numbers linked to drivers during the race, each with Change (move the number and its
 * laps to the right driver) and Unlink (back to unknown), and Swap for two drivers who carried each other's
 * transponders. Shown to a race director or admin while the race is running; the list is empty until a number is linked, but Swap is always offered because two cars may carry each other's own numbers.
 */
export function LinkedTransponderPanel({ raceId }: Props) {
  const { data: links = [], isError, refetch, relink, swap } = useLinkedTransponders(raceId);
  const { confirm, dialog } = useConfirm();
  const [picker, setPicker] = useState<Picker>(null);
  const [first, setFirst] = useState('');
  const [second, setSecond] = useState('');

  const { data: entries = [] } = useQuery({
    queryKey: raceControlQueryKeys.raceEntries(raceId),
    queryFn: () => getRaceEntries(raceId),
    enabled: picker !== null,
  });

  if (isError) return <QueryError message="Could not load the linked transponders." variant="inline" onRetry={() => refetch()} />;
  function close() {
    setPicker(null);
    setFirst('');
    setSecond('');
  }

  async function unlink(link: LinkedTransponderDto) {
    const ok = await confirm({
      title: `Unlink ${link.transponderNumber}?`,
      description: `The number goes back to Unknown Transponders and its ${link.laps} lap(s) are removed from ${link.driverName ?? 'the driver'}.`,
      confirmLabel: 'Unlink',
      destructive: true,
    });
    if (ok) relink.mutate({ transponderNumber: link.transponderNumber, entryId: null });
  }

  const label = (entry: { carNumber: string | null; racerName: string }) =>
    `Car ${entry.carNumber ?? '—'} — ${entry.racerName}`;

  return (
    <div className="mt-2 space-y-2" data-testid="linked-transponders">
      <div className="flex items-center gap-2">
        <p className="text-sm font-medium text-muted-foreground">Linked this race</p>
        <Button variant="outline" size="sm" className="h-6 px-2 text-xs" onClick={() => setPicker({ kind: 'swap' })}>
          Swap two drivers…
        </Button>
      </div>
      {links.length > 0 && <ul className="space-y-1">
        {links.map((link) => (
          <li
            key={link.transponderNumber}
            className="flex items-center gap-2 rounded-md border bg-muted/40 px-3 py-1.5 text-sm pointer-coarse:py-3"
          >
            <span className="font-mono">{link.transponderNumber}</span>
            <span>
              → <strong>{link.driverName ?? `Entry ${link.entryId}`}</strong>
              {link.carNumber && ` (car ${link.carNumber})`} · {link.laps} {link.laps === 1 ? 'lap' : 'laps'}
            </span>
            <span className="ml-auto flex gap-1">
              <Button variant="ghost" size="sm" className="h-6 px-2 text-xs" onClick={() => setPicker({ kind: 'change', link })}>
                Change…
              </Button>
              <Button variant="ghost" size="sm" className="h-6 px-2 text-xs" onClick={() => unlink(link)}>
                Unlink
              </Button>
            </span>
          </li>
        ))}
      </ul>}

      <Dialog open={picker?.kind === 'change'} onOpenChange={(open) => !open && close()}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Move {picker?.kind === 'change' ? picker.link.transponderNumber : ''}</DialogTitle>
            <DialogDescription>
              {picker?.kind === 'change' &&
                `Its ${picker.link.laps} lap(s) move with it. ${picker.link.driverName ?? 'The first driver'} loses them and the other driver gets them.`}
            </DialogDescription>
          </DialogHeader>
          <Select value={first} onValueChange={setFirst}>
            <SelectTrigger aria-label="Move to driver"><SelectValue placeholder="Select driver…" /></SelectTrigger>
            <SelectContent>
              {entries
                .filter((e) => picker?.kind !== 'change' || e.entryId !== picker.link.entryId)
                .map((e) => (
                  <SelectItem key={e.entryId} value={String(e.entryId)}>{label(e)}</SelectItem>
                ))}
            </SelectContent>
          </Select>
          <DialogFooter>
            <Button variant="ghost" onClick={close}>Cancel</Button>
            <Button
              disabled={!first || relink.isPending}
              onClick={() => {
                if (picker?.kind !== 'change') return;
                relink.mutate(
                  { transponderNumber: picker.link.transponderNumber, entryId: Number(first) },
                  { onSuccess: close },
                );
              }}
            >
              Move laps
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={picker?.kind === 'swap'} onOpenChange={(open) => !open && close()}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Swap two drivers</DialogTitle>
            <DialogDescription>
              Each gets the laps the other&apos;s transponder made, and later crossings follow. Both must have crossed
              the line on one number each. The numbers saved on their entries are not changed.
            </DialogDescription>
          </DialogHeader>
          {[
            { value: first, set: setFirst, name: 'First driver' },
            { value: second, set: setSecond, name: 'Second driver' },
          ].map((field) => (
            <Select key={field.name} value={field.value} onValueChange={field.set}>
              <SelectTrigger aria-label={field.name}><SelectValue placeholder={`${field.name}…`} /></SelectTrigger>
              <SelectContent>
                {entries.map((e) => (
                  <SelectItem key={e.entryId} value={String(e.entryId)}>{label(e)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          ))}
          <DialogFooter>
            <Button variant="ghost" onClick={close}>Cancel</Button>
            <Button
              disabled={!first || !second || first === second || swap.isPending}
              onClick={() =>
                swap.mutate({ entryIdA: Number(first), entryIdB: Number(second) }, { onSuccess: close })
              }
            >
              Swap laps
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
      {dialog}
    </div>
  );
}
