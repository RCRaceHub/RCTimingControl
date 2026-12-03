// Edits an entry's primary transponder in its table row (experimental switch entryInlineTransponder), the same
// audit-logged swap the Transponders page makes, so no trip to race control is needed before the event is running.
import { useState } from 'react';
import { toast } from 'sonner';
import { useQueryClient } from '@tanstack/react-query';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { swapTransponder } from '@/lib/raceControlApi';
import { adminQueryKeys } from '@/hooks/admin/adminQueryKeys';
import { getApiErrorMessage } from '@/lib/errors';

interface Props {
  eventId: number;
  classId: number;
  entryId: number;
  current: string | null;
  driverName: string;
}

/** The number with a pencil beside it; the pencil turns it into a box where Enter saves and Escape cancels. */
export function InlineTransponder({ eventId, classId, entryId, current, driverName }: Props) {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState('');
  const [busy, setBusy] = useState(false);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    const next = value.trim();
    if (!next || next === current) {
      setEditing(false);
      return;
    }
    setBusy(true);
    try {
      await swapTransponder(eventId, entryId, 'PRIMARY', next);
      toast.success(`${driverName}'s transponder is now ${next}.`);
      await queryClient.invalidateQueries({ queryKey: adminQueryKeys.events.entriesForClass(eventId, classId) });
      setEditing(false);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Could not change the transponder.'));
    } finally {
      setBusy(false);
    }
  }

  if (!editing) {
    return (
      <Button size="sm" variant="ghost" className="h-6 px-1" aria-label={`Edit transponder of ${driverName}`}
        onClick={() => { setValue(current ?? ''); setEditing(true); }}>
        ✎
      </Button>
    );
  }
  return (
    <form onSubmit={save} className="mt-1 flex items-center gap-1">
      <Input autoFocus className="h-7 w-28" aria-label={`New transponder for ${driverName}`} inputMode="numeric"
        value={value} onChange={e => setValue(e.target.value)}
        onKeyDown={e => { if (e.key === 'Escape') setEditing(false); }} />
      <Button type="submit" size="sm" className="h-7" disabled={busy}>Save</Button>
    </form>
  );
}
