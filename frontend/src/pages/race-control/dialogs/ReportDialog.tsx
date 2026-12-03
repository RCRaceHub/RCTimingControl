import { useRef, useState } from 'react';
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
import { useRaceStateMutations } from '@/hooks/race-control/useRaceStateMutations';
import { getApiErrorMessage } from '@/lib/errors';
import type { PenaltyRequest } from '@/lib/raceControlApi';

/** The reasons a referee can tap, each with the incident type it records. */
const REASONS = [
  { label: 'Contact', incidentType: 'COLLISION' },
  { label: 'Cut track', incidentType: 'SHORTCUT' },
  { label: 'Jump start', incidentType: 'JUMP_START' },
  { label: 'Dangerous driving', incidentType: 'DANGEROUS_DRIVING' },
  { label: 'Other', incidentType: 'OTHER' },
] as const;

/** What happens to the driver: a note only, or a time or lap penalty. */
type Outcome = { id: string; label: string; penalty: Pick<PenaltyRequest, 'penaltyType' | 'value'> | null };

const OUTCOMES: Outcome[] = [
  { id: 'none', label: 'No penalty, note only', penalty: null },
  { id: '5s', label: '5 s', penalty: { penaltyType: 'TIME', value: 5 } },
  { id: '10s', label: '10 s', penalty: { penaltyType: 'TIME', value: 10 } },
  { id: 'lap', label: '−1 lap', penalty: { penaltyType: 'LAP', value: 1 } },
];

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  raceId: number;
  eventId: number;
  /** The drivers of the race, to pick from when the dialog was not opened from one driver's row. */
  drivers: { entryId: number; driverName: string; carNumber?: string | null }[];
  /** The driver the dialog opens on, when opened from that driver's row. */
  defaultEntryId?: number;
  /** A finished race's result is recalculated, which the confirmation says. */
  raceFinished?: boolean;
};

function ReportBody({ onOpenChange, raceId, eventId, drivers, defaultEntryId, raceFinished = false }: Omit<Props, 'open'>) {
  const mutations = useRaceStateMutations(raceId, eventId);
  const [entryId, setEntryId] = useState<number>(defaultEntryId ?? 0);
  const [reason, setReason] = useState<(typeof REASONS)[number] | null>(null);
  const [note, setNote] = useState('');
  const [outcomeId, setOutcomeId] = useState('none');
  const [customSeconds, setCustomSeconds] = useState('');
  const [saving, setSaving] = useState(false);
  // A press that lands before the next render must not send the report twice; a report whose incident went through
  // but whose penalty failed is not raised a second time on retry
  const busy = useRef(false);
  const incidentRecorded = useRef(false);

  const driver = drivers.find((d) => d.entryId === entryId);
  const customValue = Number(customSeconds);
  const penalty = outcomeId === 'custom'
    ? (customValue > 0 ? { penaltyType: 'TIME' as const, value: customValue } : null)
    : OUTCOMES.find((o) => o.id === outcomeId)?.penalty ?? null;
  const needsNote = reason?.label === 'Other' && note.trim().length < 3;
  const customInvalid = outcomeId === 'custom' && penalty === null;
  const canRecord = entryId > 0 && reason !== null && !needsNote && !customInvalid && !saving;

  async function record() {
    if (!reason || entryId <= 0 || busy.current) return;
    busy.current = true;
    const text = reason.label === 'Other' ? note.trim() : note.trim() ? `${reason.label}: ${note.trim()}` : reason.label;
    setSaving(true);
    try {
      if (!incidentRecorded.current) {
        try {
          await mutations.incident.mutateAsync({ entryId, incidentType: reason.incidentType, description: text });
          incidentRecorded.current = true;
        } catch (e) {
          toast.error(getApiErrorMessage(e, 'The incident report could not be raised. Try again.'));
          return;
        }
      }
      if (penalty) {
        try {
          await mutations.penalty.mutateAsync({ entryId, ...penalty, reason: text });
        } catch (e) {
          toast.error(`The report is recorded but the penalty was not: ${getApiErrorMessage(e, 'press Record again to retry the penalty.')}`);
          return;
        }
      }
      toast.success(penalty
        ? `Recorded and penalty applied${raceFinished ? '; the result will be recalculated' : ''}`
        : 'Incident report raised');
      onOpenChange(false);
    } finally {
      busy.current = false;
      setSaving(false);
    }
  }

  return (
    <>
        <DialogHeader>
          <DialogTitle>
            {driver ? `Report: ${driver.carNumber ? `#${driver.carNumber} ` : ''}${driver.driverName}` : 'Report a driver'}
          </DialogTitle>
        </DialogHeader>
        <div className="space-y-4">
          {defaultEntryId === undefined && (
            <div className="space-y-2">
              <Label>Driver</Label>
              <div className="flex flex-wrap gap-2">
                {drivers.map((d) => (
                  <Button
                    key={d.entryId}
                    type="button"
                    size="sm"
                    variant={entryId === d.entryId ? 'default' : 'outline'}
                    aria-pressed={entryId === d.entryId}
                    onClick={() => setEntryId(d.entryId)}
                  >
                    {d.carNumber ? `#${d.carNumber} ` : ''}{d.driverName}
                  </Button>
                ))}
              </div>
            </div>
          )}
          <div className="space-y-2">
            <Label>Reason</Label>
            <div className="flex flex-wrap gap-2">
              {REASONS.map((r) => (
                <Button
                  key={r.label}
                  type="button"
                  size="sm"
                  variant={reason?.label === r.label ? 'default' : 'outline'}
                  aria-pressed={reason?.label === r.label}
                  onClick={() => setReason(r)}
                >
                  {r.label}
                </Button>
              ))}
            </div>
            {reason?.label === 'Other' && (
              <Input aria-label="What happened" placeholder="What happened" value={note} onChange={(e) => setNote(e.target.value)} />
            )}
          </div>
          <div className="space-y-2">
            <Label>What happens</Label>
            <div className="flex flex-wrap gap-2">
              {OUTCOMES.map((o) => (
                <Button
                  key={o.id}
                  type="button"
                  size="sm"
                  variant={outcomeId === o.id ? 'default' : 'outline'}
                  aria-pressed={outcomeId === o.id}
                  onClick={() => setOutcomeId(o.id)}
                >
                  {o.label}
                </Button>
              ))}
              <Button
                type="button"
                size="sm"
                variant={outcomeId === 'custom' ? 'default' : 'outline'}
                aria-pressed={outcomeId === 'custom'}
                onClick={() => setOutcomeId('custom')}
              >
                Custom…
              </Button>
            </div>
            {outcomeId === 'custom' && (
              <div className="flex items-center gap-2">
                <Input
                  type="number"
                  min={1}
                  step={0.1}
                  aria-label="Penalty seconds"
                  className="w-24"
                  value={customSeconds}
                  onChange={(e) => setCustomSeconds(e.target.value)}
                />
                <span className="text-sm text-muted-foreground">seconds</span>
              </div>
            )}
          </div>
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" disabled={saving} onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button type="button" disabled={!canRecord} variant={penalty ? 'destructive' : 'default'} onClick={() => void record()}>
            {saving ? 'Recording…' : penalty ? `Record and apply ${outcomeId === 'custom' ? `${customValue} s` : OUTCOMES.find((o) => o.id === outcomeId)?.label}` : 'Record'}
          </Button>
        </DialogFooter>
    </>
  );
}

/**
 * One dialog for what a referee does about a driver (experiment "One Report dialog"): tap a reason, tap what happens
 * to the driver, press Record. It records the incident report and, when a penalty is chosen, applies it with the
 * reason as its text, so nothing needs typing. Replaces the separate Incident and Penalty dialogs while the switch is
 * on; both requests go through the same endpoints, so the race history and the result are exactly as before.
 */
export function ReportDialog(props: Props) {
  // The form lives in the dialog's content, which is unmounted while the dialog is closed, so it opens fresh each time
  return (
    <Dialog open={props.open} onOpenChange={props.onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <ReportBody {...props} />
      </DialogContent>
    </Dialog>
  );
}

