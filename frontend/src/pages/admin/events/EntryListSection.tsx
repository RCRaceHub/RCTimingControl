import { useState } from 'react';
import { toast } from 'sonner';

import CarPhotoDialog from './CarPhotoDialog';
import { BulkPhotoImportDialog } from '@/components/BulkPhotoImportDialog';
import { useUploadCarPhotoFor } from '@/hooks/admin/useDriverMedia';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from '@/components/ui/dialog';
import { Label } from '@/components/ui/label';

import { useEntriesForClass, useWithdrawEntry } from '@/hooks/admin/useAdminEntries';
import { useRacingClasses } from '@/hooks/admin/useAdminEventClasses';
import type { AdminEntryDto, EventClassDto } from '@/lib/adminApi';
import AddWalkInEntryDialog from './AddWalkInEntryDialog';
import EntryHistoryDialog from './EntryHistoryDialog';
import { ImportedTransponderDifference } from '@/pages/race-control/transponders/ImportedTransponderDifference';
import { useRoles } from '@/hooks/useRoles';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { InlineTransponder } from './InlineTransponder';
import { PasteListButton, QuickAddRow } from './QuickAddEntries';
import { formatDateTime } from '@/lib/dates';

const entryStatusColor: Record<AdminEntryDto['status'], string> = {
  PENDING: 'bg-warning/15 text-warning',
  CONFIRMED: 'bg-success/15 text-success',
  WITHDRAWN: 'bg-muted text-muted-foreground',
};

function WithdrawDialog({
  eventId,
  classId,
  entry,
  open,
  onOpenChange,
}: {
  eventId: number;
  classId: number;
  entry: AdminEntryDto | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const withdraw = useWithdrawEntry(eventId, classId);
  const [reason, setReason] = useState('');
  const [reasonError, setReasonError] = useState<string | null>(null);

  async function handleConfirm() {
    if (!entry) return;
    if (!reason.trim()) {
      setReasonError('Please enter a reason for withdrawal.');
      return;
    }
    setReasonError(null);
    try {
      await withdraw.mutateAsync({ entryId: entry.id, reason: reason.trim() });
      toast.success(`${entry.displayName ?? 'Unknown driver'}'s entry has been withdrawn.`);
      onOpenChange(false);
      setReason('');
    } catch {
      toast.error('Could not withdraw entry. Try again.');
    }
  }

  function handleClose(open: boolean) {
    if (!open) {
      setReason('');
      setReasonError(null);
    }
    onOpenChange(open);
  }

  return (
    <Dialog open={open} onOpenChange={handleClose}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Withdraw entry?</DialogTitle>
          <DialogDescription>
            {entry &&
              `This will withdraw ${entry.displayName ?? 'Unknown driver'}'s entry for this class. To enter them again, add a walk-in or import a newer entry file.`}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-1.5">
          <Label htmlFor="withdraw-reason">Reason</Label>
          <textarea
            id="withdraw-reason"
            value={reason}
            onChange={e => setReason(e.target.value)}
            rows={3}
            className="w-full rounded-md border bg-background px-3 py-2 text-sm resize-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            placeholder="e.g. Racer requested withdrawal"
          />
          {reasonError && <p className="text-xs text-destructive">{reasonError}</p>}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => handleClose(false)}>
            Cancel
          </Button>
          <Button
            variant="destructive"
            onClick={handleConfirm}
            disabled={withdraw.isPending}
          >
            {withdraw.isPending ? 'Withdrawing…' : 'Withdraw Entry'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function EntriesTable({
  eventId,
  classId,
  canSeeHistory,
}: {
  eventId: number;
  classId: number;
  canSeeHistory: boolean;
}) {
  const { data: entries, isLoading } = useEntriesForClass(eventId, classId);
  const [withdrawTarget, setWithdrawTarget] = useState<AdminEntryDto | null>(null);
  const [withdrawOpen, setWithdrawOpen] = useState(false);
  const [historyTarget, setHistoryTarget] = useState<AdminEntryDto | null>(null);
  const [photoTarget, setPhotoTarget] = useState<AdminEntryDto | null>(null);
  const { canRunEvent, isOfficial } = useRoles();
  const inlineTransponder = useExperimentFlag('entryInlineTransponder');

  if (isLoading) {
    return (
      <div className="space-y-2 py-4">
        {[...Array(3)].map((_, i) => (
          <div key={i} className="h-10 rounded bg-muted animate-pulse" />
        ))}
      </div>
    );
  }

  if (!entries || entries.length === 0) {
    return (
      <div className="py-12 text-center">
        <h3 className="text-base font-semibold mb-1">No entries</h3>
        <p className="text-sm text-muted-foreground">
          Entries appear here when you import them from RaceHub or add a walk-in.
        </p>
      </div>
    );
  }

  return (
    <>
      <Table>
        <TableHeader className="max-sm:hidden">
          <TableRow>
            <TableHead>Driver</TableHead>
            <TableHead>Transponder</TableHead>
            <TableHead>Status</TableHead>
            <TableHead>Submitted</TableHead>
            <TableHead className="w-44" />
          </TableRow>
        </TableHeader>
        <TableBody>
          {entries.map(entry => (
            <TableRow key={entry.id} className="max-sm:flex max-sm:flex-wrap max-sm:items-center max-sm:gap-x-4 max-sm:gap-y-1 max-sm:p-3">
              <TableCell className="font-medium max-sm:w-full max-sm:p-0">
                {entry.displayName ?? 'Unknown driver'}
              </TableCell>
              <TableCell className="max-sm:p-0">
                {entry.transponderNumber ?? (
                  <span className="text-muted-foreground">—</span>
                )}
                {[entry.secondaryTransponderNumber, entry.thirdTransponderNumber, entry.fourthTransponderNumber]
                  .filter(Boolean)
                  .map(n => (
                    <span key={n} className="text-muted-foreground"> / {n}</span>
                  ))}
                <ImportedTransponderDifference
                  primary={entry.importedTransponderNumber}
                  secondary={entry.importedSecondaryTransponderNumber}
                />
                {inlineTransponder && isOfficial && entry.status !== 'WITHDRAWN' && (
                  <InlineTransponder eventId={eventId} classId={classId} entryId={entry.id}
                    current={entry.transponderNumber} driverName={entry.displayName ?? 'Unknown driver'} />
                )}
              </TableCell>
              <TableCell className="max-sm:p-0">
                <Badge className={entryStatusColor[entry.status]}>
                  {entry.status.charAt(0) + entry.status.slice(1).toLowerCase()}
                </Badge>
              </TableCell>
              <TableCell className="hidden sm:table-cell text-sm text-muted-foreground">
                {formatDateTime(entry.submittedAt)}
              </TableCell>
              <TableCell className="space-x-2 max-sm:w-full max-sm:p-0 max-sm:pt-1">
                {canSeeHistory && (
                  <Button size="sm" variant="outline" onClick={() => setHistoryTarget(entry)}>
                    History
                  </Button>
                )}
                {canRunEvent && (
                  <Button size="sm" variant="outline" onClick={() => setPhotoTarget(entry)}
                    aria-label={`Car photo of ${entry.displayName ?? 'unknown driver'}`}>
                    Car photo
                  </Button>
                )}
                {(entry.status === 'PENDING' || entry.status === 'CONFIRMED') && (
                  <Button
                    size="sm"
                    variant="destructive"
                    onClick={() => {
                      setWithdrawTarget(entry);
                      setWithdrawOpen(true);
                    }}
                  >
                    Withdraw
                  </Button>
                )}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>

      <CarPhotoDialog
        entry={photoTarget ? { id: photoTarget.id, driverName: photoTarget.displayName ?? 'Unknown driver' } : null}
        onClose={() => setPhotoTarget(null)}
      />

      {historyTarget && (
        <EntryHistoryDialog entry={historyTarget} onClose={() => setHistoryTarget(null)} />
      )}

      <WithdrawDialog
        eventId={eventId}
        classId={classId}
        entry={withdrawTarget}
        open={withdrawOpen}
        onOpenChange={open => {
          setWithdrawOpen(open);
          if (!open) setWithdrawTarget(null);
        }}
      />
    </>
  );
}

/** "Import car photos" for the entries of one class: many pictures matched to drivers by file name (#695). */
function CarPhotoImport({ eventId, classId }: { eventId: number; classId: number }) {
  const [open, setOpen] = useState(false);
  const { data: entries = [] } = useEntriesForClass(eventId, classId);
  const upload = useUploadCarPhotoFor();
  const active = entries.filter(e => e.status !== 'WITHDRAWN');
  return (
    <>
      <Button size="sm" variant="outline" disabled={active.length === 0} onClick={() => setOpen(true)}>
        Import car photos…
      </Button>
      <BulkPhotoImportDialog
        open={open}
        onOpenChange={setOpen}
        title="Import car photos"
        description="Choose many pictures at once. Each is matched to an entry in this class by the driver's name in its file name, such as Alex Rowe.jpg; change or skip any that did not match."
        targets={active.map(e => ({ id: e.id, label: e.displayName ?? `Entry ${e.id}` }))}
        save={(id, file) => upload.mutateAsync({ id, file })}
      />
    </>
  );
}

interface EntryListSectionProps {
  eventId: number;
  classes: EventClassDto[];
}

export default function EntryListSection({ eventId, classes }: EntryListSectionProps) {
  const [selectedClassIdx, setSelectedClassIdx] = useState(0);
  const [addOpen, setAddOpen] = useState(false);
  const { data: racingClasses = [] } = useRacingClasses();
  // The add-entry endpoint is for admins and race directors; referees can see entries but not add them.
  // The history names the officials who acted, so it is for admins only.
  const { isAdmin: canSeeHistory, canRunEvent: canAddEntries } = useRoles();
  const quickAdd = useExperimentFlag('entryQuickAdd');
  const pasteList = useExperimentFlag('entryPaste');

  if (classes.length === 0) {
    return (
      <div className="py-12 text-center">
        <p className="text-sm text-muted-foreground">
          Add a class to see entries.
        </p>
      </div>
    );
  }

  const selectedClass = classes[selectedClassIdx];

  return (
    <div className="space-y-4">
      {classes.length > 1 && (
        <div className="flex flex-wrap gap-2">
          {classes.map((cls, idx) => (
            <Button
              key={cls.id}
              size="sm"
              variant={idx === selectedClassIdx ? 'default' : 'outline'}
              onClick={() => setSelectedClassIdx(idx)}
            >
              {racingClasses.find(rc => rc.id === cls.racingClassId)?.name ?? `Class ${cls.racingClassId ?? cls.id}`}
            </Button>
          ))}
        </div>
      )}

      {selectedClass && (
        <>
          {canAddEntries && (
            <div className="flex justify-end gap-2">
              <CarPhotoImport eventId={eventId} classId={selectedClass.id} />
              {pasteList && <PasteListButton eventId={eventId} classId={selectedClass.id} />}
              <Button size="sm" onClick={() => setAddOpen(true)}>
                Add entry
              </Button>
            </div>
          )}
          <div className="rounded-lg border">
            <EntriesTable eventId={eventId} classId={selectedClass.id} canSeeHistory={canSeeHistory} />
            {quickAdd && canAddEntries && <QuickAddRow eventId={eventId} classId={selectedClass.id} />}
          </div>
          {canAddEntries && (
            <AddWalkInEntryDialog
              eventId={eventId}
              classId={selectedClass.id}
              open={addOpen}
              onOpenChange={setAddOpen}
            />
          )}
        </>
      )}
    </div>
  );
}
