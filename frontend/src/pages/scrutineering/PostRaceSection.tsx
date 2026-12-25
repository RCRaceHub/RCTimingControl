import { useState } from 'react';
import { Check, X } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { usePostRaceRaces, useRecordPostRaceCheck } from '@/hooks/scrutineering/useScrutineering';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

/**
 * Checks made after a race (#1161): the last finished races with the drivers whose class has after-the-race items.
 * A fail raises a flag that a referee or the race director then acts on with a penalty, or dismisses. Renders
 * nothing when no class has such an item.
 */
export function PostRaceSection({ eventId }: { eventId: number | undefined }) {
  const races = usePostRaceRaces(eventId);
  const record = useRecordPostRaceCheck(eventId);
  const { canRecordChecks } = useRoles();
  const [note, setNote] = useState('');
  if (!races.data || races.data.length === 0) return null;

  function submit(entryId: number, raceId: number, itemId: number, result: 'PASS' | 'FAIL') {
    record.mutate(
      { entryId, input: { itemId, raceId, result, note: result === 'FAIL' ? note : undefined } },
      {
        onSuccess: () => {
          if (result === 'FAIL') {
            setNote('');
            toast.warning('Fail recorded. A referee or the race director decides on a penalty.');
          }
        },
        onError: err => toast.error(getApiErrorMessage(err, 'Could not record the check.')),
      },
    );
  }

  return (
    <section aria-label="After the race" className="space-y-3 print:hidden">
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="text-lg font-semibold">After the race</h2>
        <Input
          aria-label="Note for a failed post-race check"
          placeholder="Note for a fail, such as the reading"
          className="max-w-xs"
          maxLength={500}
          value={note}
          onChange={e => setNote(e.target.value)}
        />
      </div>
      {races.data.map(r => (
        <div key={r.raceId} className="space-y-1">
          <h3 className="font-medium">{r.label}</h3>
          <ul className="divide-y rounded-md border text-sm">
            {r.drivers.map(d => (
              <li key={d.entryId} className="flex flex-wrap items-center gap-3 px-3 py-1">
                <span className="min-w-40 font-medium">
                  {d.name}{d.carNumber && <span className="ml-2 text-muted-foreground">#{d.carNumber}</span>}
                </span>
                {d.items.map(s => (
                  <span key={s.item.id} className="inline-flex items-center gap-1">
                    <span title={s.item.limitText ?? undefined}>{s.item.name}</span>
                    <Button
                      size="icon"
                      variant="ghost"
                      disabled={!canRecordChecks || record.isPending}
                      aria-label={`Pass ${s.item.name} after the race for ${d.name}`}
                      className={cn(s.state === 'PASSED' && 'bg-success/15 text-success')}
                      onClick={() => submit(d.entryId, r.raceId, s.item.id, 'PASS')}
                    >
                      <Check className="h-4 w-4" />
                    </Button>
                    <Button
                      size="icon"
                      variant="ghost"
                      disabled={!canRecordChecks || record.isPending}
                      aria-label={`Fail ${s.item.name} after the race for ${d.name}`}
                      className={cn(s.state === 'FAILED' && 'bg-destructive/15 text-destructive')}
                      onClick={() => submit(d.entryId, r.raceId, s.item.id, 'FAIL')}
                    >
                      <X className="h-4 w-4" />
                    </Button>
                  </span>
                ))}
              </li>
            ))}
          </ul>
        </div>
      ))}
    </section>
  );
}
