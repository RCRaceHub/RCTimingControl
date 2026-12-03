// Faster ways to add walk-ins to a class on the Entries tab: a row under the table (experimental switch
// entryQuickAdd) and a pasted list (entryPaste). Both need only a name and a primary transponder; the Add entry
// dialog stays for secondary transponders, other classes and choosing between similar drivers.
import { useRef, useState } from 'react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { useQuickAddEntry } from '@/hooks/admin/useQuickAddEntry';
import { parsePastedEntries } from '@/lib/pastedEntries';

interface Props {
  eventId: number;
  classId: number;
}

/** One line under the entries: name, transponder, Enter. The name box keeps focus so a list can be typed straight in. */
export function QuickAddRow({ eventId, classId }: Props) {
  const [name, setName] = useState('');
  const [transponder, setTransponder] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const nameBox = useRef<HTMLInputElement>(null);
  const { add } = useQuickAddEntry(eventId, classId);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim() || !transponder.trim()) {
      setError('Enter a name and a transponder number.');
      return;
    }
    setBusy(true);
    const outcome = await add(name, transponder);
    setBusy(false);
    if (outcome.ok) {
      toast.success(`Entry added for ${name.trim()}.`);
      outcome.warnings.forEach(w => toast.warning(w));
      setName('');
      setTransponder('');
      setError(null);
      setTimeout(() => nameBox.current?.focus(), 0);
    } else {
      setError(outcome.reason);
      // The boxes were disabled while it ran, so focus has to come back
      setTimeout(() => nameBox.current?.focus(), 0);
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-wrap items-center gap-2 border-t p-3" aria-label="Quick add a walk-in">
      <Input ref={nameBox} className="w-56" placeholder="Name" aria-label="Quick add name" value={name} disabled={busy}
        onChange={e => setName(e.target.value)} />
      <Input className="w-36" placeholder="Transponder" aria-label="Quick add transponder" inputMode="numeric" disabled={busy}
        value={transponder} onChange={e => setTransponder(e.target.value)} />
      <Button type="submit" size="sm" disabled={busy}>{busy ? 'Adding…' : 'Add'}</Button>
      {error && <p role="alert" className="w-full text-xs text-destructive">{error}</p>}
    </form>
  );
}

/** "Paste a list": one driver per line as {@code name, number}, checked and then added one after the other. */
export function PasteListButton({ eventId, classId }: Props) {
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [failures, setFailures] = useState<string[]>([]);
  const { add } = useQuickAddEntry(eventId, classId);
  const parsed = parsePastedEntries(text);

  async function addAll() {
    setBusy(true);
    const failed: string[] = [];
    const left: string[] = [];
    const warnings = new Set<string>();
    let added = 0;
    for (const entry of parsed.entries) {
      const outcome = await add(entry.name, entry.transponder);
      if (outcome.ok) {
        added++;
        outcome.warnings.forEach(w => warnings.add(w));
      } else {
        failed.push(`${entry.name}: ${outcome.reason}`);
        left.push(`${entry.name}, ${entry.transponder}`);
      }
    }
    setBusy(false);
    warnings.forEach(w => toast.warning(w));
    if (added > 0) toast.success(`${added} ${added === 1 ? 'entry' : 'entries'} added.`);
    if (failed.length === 0) {
      setText('');
      setFailures([]);
      setOpen(false);
    } else {
      // Keep only the lines that failed so the list can be fixed and sent again without doubling the rest
      setText(left.join('\n'));
      setFailures(failed);
    }
  }

  function onOpenChange(next: boolean) {
    // Closing mid-run would hide which lines were added
    if (busy) return;
    if (!next) setFailures([]);
    setOpen(next);
  }

  return (
    <>
      <Button size="sm" variant="outline" onClick={() => setOpen(true)}>Paste a list…</Button>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Paste a list of drivers</DialogTitle>
            <DialogDescription>
              One driver per line, name then transponder number, such as Sam Speed, 123456. A list copied from a
              spreadsheet works too.
            </DialogDescription>
          </DialogHeader>
          <textarea
            aria-label="Drivers to add"
            value={text}
            onChange={e => setText(e.target.value)}
            rows={8}
            className="w-full rounded-md border bg-background px-3 py-2 font-mono text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            placeholder={'Sam Speed, 123456\nRuth Chassis, 234567'}
          />
          {parsed.problems.length > 0 && (
            <ul className="space-y-1 text-xs text-warning">
              {parsed.problems.map(p => <li key={`${p.line}|${p.reason}`}>“{p.line}”: {p.reason}</li>)}
            </ul>
          )}
          {failures.length > 0 && (
            <ul role="alert" className="space-y-1 text-xs text-destructive">
              {failures.map(f => <li key={f}>{f}</li>)}
            </ul>
          )}
          <DialogFooter>
            <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
            <Button onClick={addAll} disabled={busy || parsed.entries.length === 0}>
              {busy ? 'Adding…' : `Add ${parsed.entries.length} ${parsed.entries.length === 1 ? 'entry' : 'entries'}`}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
