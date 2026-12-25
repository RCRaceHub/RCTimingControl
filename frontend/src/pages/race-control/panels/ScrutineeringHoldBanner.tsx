import { useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useScrutineeringHold, useScrutineeringHoldActions } from '@/hooks/scrutineering/useScrutineering';
import { getApiErrorMessage } from '@/lib/errors';

/**
 * Shown on a race that is held for scrutineering (#1156): who is still unchecked, a Release for when the checks are
 * done, and an override that needs a reason (kept in the audit log) to start with drivers unchecked. The server
 * refuses Start while the hold is on, so this only explains it. Renders nothing when the race is not held.
 */
export function ScrutineeringHoldBanner({ raceId }: { raceId: number }) {
  const on = useExperimentFlag('scrutineering');
  const { data } = useScrutineeringHold(raceId, on);
  const { release } = useScrutineeringHoldActions(raceId);
  const [reason, setReason] = useState('');
  if (!on || !data?.held) return null;
  const open = data.uncheckedEntryIds.length;

  function run(text: string) {
    release.mutate(text, {
      onSuccess: () => setReason(''),
      onError: err => toast.error(getApiErrorMessage(err, 'Could not release the hold.')),
    });
  }

  return (
    <div role="alert" className="flex flex-col gap-2 rounded-md border border-warning bg-warning/15 p-3 text-sm">
      <p className="font-medium">
        Held for scrutineering: {open === 0 ? 'everyone is checked' : `${open} driver${open === 1 ? '' : 's'} not yet checked`}.
        Start is refused until the checks are done or the hold is released.
      </p>
      <div className="flex flex-wrap items-center gap-2">
        {open === 0 && <Button size="sm" onClick={() => run('')} disabled={release.isPending}>Release hold</Button>}
        {open > 0 && (
          <>
            <Input
              aria-label="Reason for starting with drivers unchecked"
              placeholder="Reason to start anyway"
              className="max-w-xs"
              value={reason}
              maxLength={500}
              onChange={e => setReason(e.target.value)}
            />
            <Button
              size="sm"
              variant="outline"
              disabled={release.isPending || reason.trim() === ''}
              onClick={() => run(reason)}
            >
              Override and release
            </Button>
          </>
        )}
      </div>
    </div>
  );
}
