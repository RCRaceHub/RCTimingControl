import { useState } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { QueryError } from '@/components/QueryError';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { useLoadSuggestions, useSaveScrutineeringTemplate, useScrutineeringTemplate } from '@/hooks/scrutineering/useScrutineering';
import { getApiErrorMessage } from '@/lib/errors';
import type { ScrutineeringItem } from '@/lib/scrutineeringApi';

const BLANK: ScrutineeringItem = {
  name: '', limitText: '', applies: 'ALL', randomPercent: 10, carryOver: 'EVERY_HEAT', postRace: false,
};

/** An item being edited, with a key of its own so removing a row in the middle keeps each row's typing. */
type Row = ScrutineeringItem & { rowKey: number };
let nextRowKey = 1;
/** The saved fields of a row. */
const toItem = (row: Row): ScrutineeringItem => ({
  id: row.id, name: row.name, limitText: row.limitText, applies: row.applies, randomPercent: row.randomPercent,
  carryOver: row.carryOver, postRace: row.postRace,
});
const toRows = (items: ScrutineeringItem[]): Row[] => items.map(i => ({ ...i, rowKey: nextRowKey++ }));

/** The editor itself, mounted once the saved checklist has loaded so it starts from it. */
function Editor({ racingClassId, initial, onClose }: {
  racingClassId: number;
  initial: ScrutineeringItem[];
  onClose: () => void;
}) {
  const [items, setItems] = useState<Row[]>(() => toRows(initial));
  const save = useSaveScrutineeringTemplate(racingClassId);
  const suggestions = useLoadSuggestions();

  const change = (index: number, patch: Partial<ScrutineeringItem>) =>
    setItems(list => list.map((item, i) => (i === index ? { ...item, ...patch } : item)));

  function loadSuggestions() {
    suggestions.mutate(undefined, {
      onSuccess: loaded => setItems(toRows(loaded)),
      onError: err => toast.error(getApiErrorMessage(err, 'Could not load the suggestions.')),
    });
  }

  function submit() {
    if (items.some(i => i.name.trim() === '')) {
      toast.error('Every item needs a name.');
      return;
    }
    save.mutate(items.map(row => toItem(row)), {
      onSuccess: () => { toast.success('Checklist saved.'); onClose(); },
      onError: err => toast.error(getApiErrorMessage(err, 'Could not save the checklist.')),
    });
  }

  return (
    <>
      <div className="max-h-[60vh] space-y-3 overflow-y-auto">
        {items.length === 0 && <p className="text-sm text-muted-foreground">No items yet.</p>}
        {items.map((item, i) => (
          <div key={item.rowKey} className="grid grid-cols-12 items-center gap-2 rounded-md border p-2">
            <Input aria-label={`Item ${i + 1} name`} placeholder="Item, such as Weight" className="col-span-3"
              value={item.name} maxLength={100} onChange={e => change(i, { name: e.target.value })} />
            <Input aria-label={`Item ${i + 1} limit`} placeholder="Limit shown to the scrutineer" className="col-span-4"
              value={item.limitText ?? ''} maxLength={255} onChange={e => change(i, { limitText: e.target.value })} />
            <select aria-label={`Item ${i + 1} applies to`} className="col-span-2 h-9 rounded-md border bg-background px-2 text-sm"
              value={item.applies} disabled={item.postRace}
              onChange={e => change(i, { applies: e.target.value as 'ALL' | 'RANDOM' })}>
              <option value="ALL">Every driver</option>
              <option value="RANDOM">Random</option>
            </select>
            <div className="col-span-2 flex items-center gap-1 text-sm">
              {item.applies === 'RANDOM' && (
                <>
                  <Input aria-label={`Item ${i + 1} random percent`} type="number" min={1} max={100} className="w-16"
                    value={item.randomPercent}
                    onChange={e => change(i, { randomPercent: Math.min(100, Math.max(1, Number(e.target.value) || 1)) })} />
                  %
                </>
              )}
            </div>
            <Button variant="ghost" size="icon-sm" className="col-span-1" aria-label={`Remove item ${i + 1}`}
              onClick={() => setItems(list => list.filter((_, n) => n !== i))}>
              <Trash2 className="h-4 w-4 text-destructive" />
            </Button>
            <select aria-label={`Item ${i + 1} pass lasts`} className="col-span-4 col-start-4 h-9 rounded-md border bg-background px-2 text-sm"
              value={item.carryOver} onChange={e => change(i, { carryOver: e.target.value as 'EVERY_HEAT' | 'ONCE' })}>
              <option value="EVERY_HEAT">A pass lasts one heat</option>
              <option value="ONCE">A pass lasts the meeting</option>
            </select>
            <label className="col-span-4 flex items-center gap-2 text-sm">
              <input type="checkbox" aria-label={`Item ${i + 1} is checked after the race`} checked={item.postRace}
                onChange={e => change(i, e.target.checked ? { postRace: true, applies: 'ALL' } : { postRace: false })} />
              Checked after the race (a fail raises a flag for a referee)
            </label>
          </div>
        ))}
      </div>
      <DialogFooter className="sm:justify-between">
        <div className="flex gap-2">
          <Button variant="outline" onClick={() => setItems(list => [...list, ...toRows([BLANK])])}>
            <Plus className="mr-1 h-4 w-4" />Add item
          </Button>
          <Button variant="outline" onClick={loadSuggestions}>Load BRCA suggestions</Button>
        </div>
        <Button onClick={submit} disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Save'}</Button>
      </DialogFooter>
    </>
  );
}

/**
 * Admin → Classes → Scrutineering checklist (#1156): the club's template for one racing class. An event takes its own
 * copy the first time it uses the class, so editing this never changes an event that already has one.
 */
export function ChecklistDialog({ racingClassId, className, onClose }: {
  racingClassId: number;
  className: string;
  onClose: () => void;
}) {
  const template = useScrutineeringTemplate(racingClassId);
  return (
    <Dialog open onOpenChange={open => { if (!open) onClose(); }}>
      <DialogContent className="sm:max-w-4xl">
        <DialogHeader>
          <DialogTitle>Scrutineering checklist: {className}</DialogTitle>
          <DialogDescription>
            Limits are shown to the scrutineer as text. A random item is drawn each round at the percentage given.
          </DialogDescription>
        </DialogHeader>
        {template.isError && <QueryError message="Could not load the checklist." onRetry={template.refetch} />}
        {template.data && <Editor racingClassId={racingClassId} initial={template.data} onClose={onClose} />}
      </DialogContent>
    </Dialog>
  );
}
