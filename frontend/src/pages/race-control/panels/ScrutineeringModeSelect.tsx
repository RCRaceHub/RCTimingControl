import { toast } from 'sonner';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useScrutineeringMode, useSetScrutineeringMode } from '@/hooks/scrutineering/useScrutineering';
import { useRoles } from '@/hooks/useRoles';
import type { ScrutineeringMode } from '@/lib/scrutineeringApi';

const OPTIONS: { value: ScrutineeringMode; label: string }[] = [
  { value: 'OFF', label: 'Off' },
  { value: 'RECORD', label: 'Record checks only' },
  { value: 'HOLD', label: 'Hold the start for scrutineering' },
];

/**
 * Whether this event collects scrutineering checks, and whether an unchecked driver holds a heat's start (#1156).
 * Only shown while the scrutineering experiment is on. Anyone can see it; the race director and admins change it.
 */
export function ScrutineeringModeSelect({ eventId }: { eventId: number }) {
  const on = useExperimentFlag('scrutineering');
  const { canRunEvent } = useRoles();
  const { data: mode } = useScrutineeringMode(eventId, on);
  const change = useSetScrutineeringMode(eventId);
  if (!on) return null;
  return (
    <label className="flex items-center gap-2 text-xs text-muted-foreground">
      Scrutineering
      <select
        className="h-6 rounded border bg-background px-1 text-xs text-foreground"
        value={mode ?? 'OFF'}
        onChange={e => change.mutate(e.target.value as ScrutineeringMode, {
          onError: () => toast.error('Could not change scrutineering for this event.'),
        })}
        disabled={!canRunEvent || !mode || change.isPending}
        aria-label="How this event uses scrutineering"
      >
        {OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
      </select>
    </label>
  );
}
