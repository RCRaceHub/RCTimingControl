import { useState } from 'react';
import { toast } from 'sonner';

import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { QueryError } from '@/components/QueryError';
import { useCompetitorTransponderMutations, useCompetitorTransponders } from '@/hooks/admin/useAdminCompetitors';
import type { CompetitorSummaryDto, KnownTransponderDto } from '@/lib/adminApi';
import { getApiErrorMessage } from '@/lib/errors';

const SOURCE_LABELS: Record<KnownTransponderDto['source'], string> = {
  ENTRY: 'Event entry',
  IMPORT: 'Import',
  LINK: 'Race control link',
  PRACTICE: 'Practice',
  MANUAL: 'Added by hand',
};

interface CompetitorTranspondersDialogProps {
  competitor: CompetitorSummaryDto;
  /** Whether the official may add numbers or mark them in use or not (race director or admin) */
  canEdit: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * A driver's whole transponder history (#1177): every number linked to them through entries, imports, race control
 * links and practice, with no limit. A number marked no longer in use stays here as history but is not used to
 * name cars in practice. Adding or removing a number here does not change any entry.
 */
export function CompetitorTranspondersDialog({ competitor, canEdit, onOpenChange }: CompetitorTranspondersDialogProps) {
  const query = useCompetitorTransponders(competitor.id, true);
  const { add, update } = useCompetitorTransponderMutations(competitor.id);
  const [number, setNumber] = useState('');
  const [label, setLabel] = useState('');
  const fail = (error: unknown) => toast.error(getApiErrorMessage(error, 'Could not save. Try again.'));

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Transponders of {competitor.displayName}</DialogTitle>
          <DialogDescription>
            Every number this driver has been linked to, newest first. Entries keep their own numbers for racing;
            this list is used to recognise the driver in practice.
          </DialogDescription>
        </DialogHeader>

        {query.isError && <QueryError message="Could not load the transponders." onRetry={() => query.refetch()} />}
        {query.data && query.data.length === 0 && (
          <p className="text-sm text-muted-foreground">No transponders yet.</p>
        )}
        {query.data && query.data.length > 0 && (
          <ul className="space-y-2">
            {query.data.map(t => (
              <li key={t.transponderNumber} className="flex flex-wrap items-center gap-2 text-sm">
                <span className="font-mono">{t.transponderNumber}</span>
                {t.label && <span className="text-muted-foreground">{t.label}</span>}
                <Badge variant="outline">{SOURCE_LABELS[t.source]}</Badge>
                <span className="text-xs text-muted-foreground">
                  last seen {new Date(t.lastSeenAt).toLocaleDateString()}
                </span>
                {!t.active && <Badge variant="outline">No longer in use</Badge>}
                {canEdit && (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={update.isPending}
                    onClick={() => update.mutate({ number: t.transponderNumber, active: !t.active }, { onError: fail })}
                    aria-label={`${t.active ? 'Remove' : 'Bring back'} transponder ${t.transponderNumber}`}
                  >
                    {t.active ? 'Remove' : 'Bring back'}
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}

        {canEdit && (
          <form
            className="flex items-end gap-2"
            onSubmit={e => {
              e.preventDefault();
              if (!number.trim()) return;
              add.mutate({ number: number.trim(), label: label.trim() || undefined }, {
                onSuccess: () => {
                  setNumber('');
                  setLabel('');
                },
                onError: fail,
              });
            }}
          >
            <div className="space-y-1">
              <Label htmlFor="known-transponder-number">Number</Label>
              <Input id="known-transponder-number" value={number} maxLength={50}
                onChange={e => setNumber(e.target.value)} />
            </div>
            <div className="space-y-1">
              <Label htmlFor="known-transponder-label">Label (optional)</Label>
              <Input id="known-transponder-label" value={label} maxLength={100}
                onChange={e => setLabel(e.target.value)} />
            </div>
            <Button type="submit" disabled={add.isPending || !number.trim()}>Add</Button>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}
