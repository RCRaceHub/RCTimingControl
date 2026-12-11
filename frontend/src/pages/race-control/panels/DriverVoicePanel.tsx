import { Checkbox } from '@/components/ui/checkbox';
import { Label } from '@/components/ui/label';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useDriverVoiceRace } from '@/hooks/race-control/useDriverVoiceRace';

/**
 * The race director's off switch for the driver voice experiment on this race (#1007): a tick that stops the spoken
 * calls to drivers' phones, for a race where they should not be used. Shown only while the experiment is on.
 */
export function DriverVoicePanel({ raceId }: { raceId: number }) {
  const on = useExperimentFlag('driverVoice');
  const { enabled, loading, toggle, pending } = useDriverVoiceRace(raceId, on);
  if (!on) return null;
  return (
    <section aria-label="Driver voice" className="mt-2 flex items-center gap-2 text-sm text-muted-foreground">
      <Checkbox
        id={`driver-voice-${raceId}`}
        checked={enabled}
        disabled={pending || loading}
        onCheckedChange={v => toggle(v === true)}
      />
      <Label htmlFor={`driver-voice-${raceId}`} className="font-normal">Driver voice on this race (calls to drivers' phones)</Label>
    </section>
  );
}
