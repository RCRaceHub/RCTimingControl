import { toast } from 'sonner';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { useFlagActions, useScrutineeringFlags } from '@/hooks/scrutineering/useScrutineering';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorMessage } from '@/lib/errors';

/**
 * The cars an official flagged for a recheck (#1161), each with a Cleared button once the scrutineer has looked at
 * the car again. A flagged car cannot start until it is cleared. Also lists the failed post-race checks that are
 * waiting for a referee or the race director, so the scrutineer can see what happened. Renders nothing without flags.
 */
export function ScrutineerFlagsSection({ eventId }: { eventId: number | undefined }) {
  const flags = useScrutineeringFlags(eventId);
  const { decide } = useFlagActions(eventId);
  const { canRecordChecks } = useRoles();
  const open = (flags.data ?? []).filter(f => f.status === 'OPEN');
  if (open.length === 0) return null;

  return (
    <section aria-label="Flags" className="space-y-2 rounded-md border border-warning bg-warning/15 p-3 print:hidden">
      <h2 className="font-semibold">Flags</h2>
      <ul className="space-y-2 text-sm">
        {open.map(f => (
          <li key={f.id} className="flex flex-wrap items-center gap-2">
            <Badge variant="outline">{f.kind === 'RECHECK' ? 'Recheck' : 'Waiting for a referee'}</Badge>
            <span className="font-medium">{f.driver}</span>
            {f.race && <span className="text-muted-foreground">{f.race}</span>}
            {f.reason && <span className="text-muted-foreground">{f.reason}</span>}
            {f.kind === 'RECHECK' && (
              <Button
                size="sm"
                disabled={!canRecordChecks || decide.isPending}
                onClick={() => decide.mutate(
                  { flagId: f.id, action: 'clear' },
                  { onError: err => toast.error(getApiErrorMessage(err, 'Could not clear the flag.')) },
                )}
              >
                Checked, clear
              </Button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
