import { useState } from 'react';
import { toast } from 'sonner';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import {
  useFlagActions,
  useOpenRaces,
  useScrutineeringFlags,
} from '@/hooks/scrutineering/useScrutineering';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorMessage } from '@/lib/errors';
import type { ScrutineeringFlag } from '@/lib/scrutineeringApi';

/**
 * The scrutineering flags of the event for the referee and race director (#1161): a failed post-race check waits
 * here for a referee or the race director to apply a penalty in that race, or dismiss; a car flagged for a recheck
 * cannot start until a scrutineer clears it. Either a referee or the race director can decide. Renders nothing while
 * the scrutineering experiment is off.
 */
export function ScrutineeringFlagsPanel({ eventId }: { eventId: number }) {
  const on = useExperimentFlag('scrutineering');
  const { isOfficial } = useRoles();
  const flags = useScrutineeringFlags(eventId, on);
  const races = useOpenRaces(on ? eventId : undefined);
  const { raiseRecheck, decide, penalise } = useFlagActions(eventId);
  const [open, setOpen] = useState(false);
  const [entryId, setEntryId] = useState('');
  const [reason, setReason] = useState('');
  const [penaltyType, setPenaltyType] = useState<'LAP' | 'TIME'>('TIME');
  const [penaltyValue, setPenaltyValue] = useState('10');
  if (!on || !isOfficial) return null;

  const active = (flags.data ?? []).filter(f => f.status === 'OPEN');
  const drivers = new Map<number, string>();
  for (const r of races.data ?? []) for (const d of r.drivers) drivers.set(d.entryId, `${d.name}${d.carNumber ? ` #${d.carNumber}` : ''}`);
  const needsDecision = active.filter(f => f.kind === 'POST_RACE').length;

  function penaliseFlag(flag: ScrutineeringFlag) {
    const value = Number(penaltyValue);
    if (!(value > 0)) {
      toast.error('Give the penalty as a number above zero.');
      return;
    }
    penalise.mutate(
      { flagId: flag.id, penaltyType, value },
      {
        onSuccess: () => toast.success('Penalty applied.'),
        onError: err => toast.error(getApiErrorMessage(err, 'Could not apply the penalty.')),
      },
    );
  }

  function decideFlag(flag: ScrutineeringFlag, action: 'dismiss') {
    decide.mutate(
      { flagId: flag.id, action },
      { onError: err => toast.error(getApiErrorMessage(err, 'Could not update the flag.')) },
    );
  }

  function flagForRecheck() {
    raiseRecheck.mutate(
      { entryId: Number(entryId), note: reason },
      {
        onSuccess: () => { setEntryId(''); setReason(''); toast.success('Flagged for a recheck.'); },
        onError: err => toast.error(getApiErrorMessage(err, 'Could not flag the car.')),
      },
    );
  }

  return (
    <div className="border-b bg-muted/40 px-4 py-1 shrink-0">
      <Button variant="ghost" size="sm" className="h-6 px-2 text-xs" aria-expanded={open} onClick={() => setOpen(o => !o)}>
        Scrutineering flags
        {active.length > 0 && (
          <Badge variant="outline" className={needsDecision > 0 ? 'ml-2 text-warning' : 'ml-2'}>{active.length}</Badge>
        )}
      </Button>
      {open && (
        <div className="space-y-3 py-2 text-sm">
          {active.length === 0 && <p className="text-muted-foreground">No flags.</p>}
          <ul className="space-y-2">
            {active.map(f => (
              <li key={f.id} className="flex flex-wrap items-center gap-2">
                <Badge variant="outline">{f.kind === 'POST_RACE' ? 'Failed after the race' : 'Recheck'}</Badge>
                <span className="font-medium">{f.driver}</span>
                {f.race && <span className="text-muted-foreground">{f.race}</span>}
                {f.reason && <span className="text-muted-foreground">{f.reason}</span>}
                {f.kind === 'POST_RACE' ? (
                  <>
                    <select
                      aria-label="Penalty type"
                      className="h-8 rounded border bg-background px-2 text-sm"
                      value={penaltyType}
                      onChange={e => setPenaltyType(e.target.value as 'LAP' | 'TIME')}
                    >
                      <option value="TIME">Seconds added</option>
                      <option value="LAP">Laps off</option>
                    </select>
                    <Input
                      aria-label="Penalty amount"
                      type="number"
                      min={1}
                      className="w-20"
                      value={penaltyValue}
                      onChange={e => setPenaltyValue(e.target.value)}
                    />
                    <Button size="sm" variant="destructive" disabled={penalise.isPending} onClick={() => penaliseFlag(f)}>
                      Apply penalty
                    </Button>
                    <Button size="sm" variant="outline" disabled={decide.isPending} onClick={() => decideFlag(f, 'dismiss')}>
                      Dismiss
                    </Button>
                  </>
                ) : (
                  <Button size="sm" variant="outline" disabled={decide.isPending} onClick={() => decideFlag(f, 'dismiss')}>
                    Withdraw
                  </Button>
                )}
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap items-center gap-2">
            <select
              aria-label="Car to recheck"
              className="h-8 rounded border bg-background px-2 text-sm"
              value={entryId}
              onChange={e => setEntryId(e.target.value)}
            >
              <option value="">Flag a car for a recheck…</option>
              {[...drivers].map(([id, label]) => <option key={id} value={id}>{label}</option>)}
            </select>
            <Input
              aria-label="Why the car needs a recheck"
              placeholder="What to look at (optional)"
              className="max-w-xs"
              maxLength={500}
              value={reason}
              onChange={e => setReason(e.target.value)}
            />
            <Button size="sm" disabled={entryId === '' || raiseRecheck.isPending} onClick={flagForRecheck}>
              Flag for recheck
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
