import { useMemo, useState } from 'react';
import { Check, X } from 'lucide-react';
import { toast } from 'sonner';
import { QueryError } from '@/components/QueryError';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { useOpenRaces, useRecordCheck, useScrutineeringEvents } from '@/hooks/scrutineering/useScrutineering';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { PostRaceSection } from './PostRaceSection';
import { ScrutineerFlagsSection } from './ScrutineerFlagsSection';
import { matchesSearch } from '@/lib/scrutineerSearch';
import type { ScrutineerDriver, ScrutineerRace } from '@/lib/scrutineeringApi';

/** A fail waiting for its note. */
interface PendingFail {
  race: ScrutineerRace;
  driver: ScrutineerDriver;
  itemId: number;
  itemName: string;
}

/**
 * The scrutineer's own screen (#1156): the races whose checks are open, a row per driver and a column per checklist
 * item, with search by name, car number or transponder. A scrutineer-only account reaches nothing else. Directors and
 * referees can look but only a scrutineer or admin records.
 */
export default function ScrutineerPage() {
  const events = useScrutineeringEvents();
  const [eventId, setEventId] = useState<number | undefined>();
  const activeEventId = eventId ?? events.data?.[0]?.id;
  const races = useOpenRaces(activeEventId);
  const record = useRecordCheck(activeEventId);
  const { canRecordChecks } = useRoles();
  const [search, setSearch] = useState('');
  const [raceId, setRaceId] = useState<number | undefined>();
  const [pending, setPending] = useState<PendingFail | null>(null);
  const [note, setNote] = useState('');

  const race = useMemo(
    () => races.data?.find(r => r.raceId === raceId) ?? races.data?.[0],
    [races.data, raceId],
  );
  // Drivers of different classes have different checklists, so each group of drivers sharing one gets its own table
  const groups = useMemo(() => {
    const byItems = new Map<string, ScrutineerDriver[]>();
    for (const d of race?.drivers ?? []) {
      if (!matchesSearch(d, search)) continue;
      const key = d.items.map(i => i.item.id).join(',');
      byItems.set(key, [...(byItems.get(key) ?? []), d]);
    }
    return [...byItems.values()];
  }, [race, search]);

  function submit(r: ScrutineerRace, d: ScrutineerDriver, itemId: number, result: 'PASS' | 'FAIL', failNote?: string) {
    record.mutate(
      { entryId: d.entryId, input: { itemId, raceId: r.raceId, result, note: failNote } },
      {
        onSuccess: () => setPending(null),
        onError: err => toast.error(getApiErrorMessage(err, 'Could not record the check.')),
      },
    );
  }

  if (events.isError) {
    return <QueryError variant="page" message="Could not load the events." onRetry={events.refetch} />;
  }

  return (
    <main className="mx-auto max-w-6xl space-y-4 p-4">
      <div className="hidden print:block">
        {races.data?.map(r => (
          <section key={r.raceId} className="mb-8 break-inside-avoid">
            <h2 className="mb-2 text-lg font-semibold">{r.label}</h2>
            <table className="w-full border-collapse text-sm">
              <thead>
                <tr>
                  <th className="border p-1 text-left">Grid</th>
                  <th className="border p-1 text-left">Driver</th>
                  {(r.drivers[0]?.items ?? []).map(c => <th key={c.item.id} className="border p-1 text-left">{c.item.name}</th>)}
                  <th className="border p-1 text-left">Notes</th>
                </tr>
              </thead>
              <tbody>
                {r.drivers.map(d => (
                  <tr key={d.entryId}>
                    <td className="border p-1">{d.gridPosition ?? ''}</td>
                    <td className="border p-1">{d.name}{d.carNumber ? ` #${d.carNumber}` : ''}</td>
                    {d.items.map(c => <td key={c.item.id} className="h-8 w-20 border p-1" />)}
                    <td className="h-8 w-48 border p-1" />
                  </tr>
                ))}
              </tbody>
            </table>
          </section>
        ))}
      </div>
      <header className="flex flex-wrap items-center gap-3 print:hidden">
        <h1 className="text-xl font-semibold">Scrutineering</h1>
        {events.data && events.data.length > 1 && (
          <select
            aria-label="Event"
            className="rounded-md border bg-background px-2 py-1 text-sm"
            value={activeEventId}
            onChange={e => { setEventId(Number(e.target.value)); setRaceId(undefined); }}
          >
            {events.data.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
          </select>
        )}
        <Input
          aria-label="Search by car number, name or transponder"
          placeholder="Car number, name or transponder"
          className="max-w-xs"
          value={search}
          onChange={e => setSearch(e.target.value)}
        />
        <Button variant="outline" size="sm" onClick={() => window.print()}>Print sheet</Button>
      </header>

      {events.data && events.data.length === 0 && (
        <p className="text-muted-foreground">
          No event is collecting checks. Switch scrutineering on for an event under Experimental and the event's settings.
        </p>
      )}
      <ScrutineerFlagsSection eventId={activeEventId} />
      {races.isError && <QueryError variant="banner" message="Could not load the open races." onRetry={races.refetch} />}

      {races.data && races.data.length > 0 && (
        <div role="tablist" aria-label="Open races" className="flex flex-wrap gap-2 print:hidden">
          {races.data.map(r => (
            <Button
              key={r.raceId}
              role="tab"
              aria-selected={r.raceId === race?.raceId}
              variant={r.raceId === race?.raceId ? 'default' : 'outline'}
              size="sm"
              onClick={() => setRaceId(r.raceId)}
            >
              {r.label}
              {r.held && <Badge variant="outline" className="ml-2 text-warning">held</Badge>}
            </Button>
          ))}
        </div>
      )}

      {race && (
        <div className="space-y-6 print:hidden">
          {groups.map(group => (
            <Table key={group[0].entryId}>
              <TableHeader>
                <TableRow>
                  <TableHead>Grid</TableHead>
                  <TableHead>Driver</TableHead>
                  {group[0].items.map(c => (
                    <TableHead key={c.item.id} title={c.item.limitText ?? undefined}>{c.item.name}</TableHead>
                  ))}
                  <TableHead>Status</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {group.map(d => (
                  <TableRow key={d.entryId}>
                    <TableCell>{d.gridPosition ?? ''}</TableCell>
                    <TableCell>
                      <span className="font-medium">{d.name}</span>
                      {d.carNumber && <span className="ml-2 text-muted-foreground">#{d.carNumber}</span>}
                    </TableCell>
                    {d.items.map(s => (
                      <TableCell key={s.item.id}>
                        {!s.required ? (
                          <span className="text-muted-foreground" title="Not picked this round">–</span>
                        ) : (
                          <span className="inline-flex items-center gap-1">
                            <Button
                              size="icon"
                              variant="ghost"
                              disabled={!canRecordChecks || record.isPending}
                              aria-label={`Pass ${s.item.name} for ${d.name}`}
                              className={cn(s.state === 'PASSED' && 'bg-success/15 text-success')}
                              onClick={() => submit(race, d, s.item.id, 'PASS')}
                            >
                              <Check className="h-4 w-4" />
                            </Button>
                            <Button
                              size="icon"
                              variant="ghost"
                              disabled={!canRecordChecks || record.isPending}
                              aria-label={`Fail ${s.item.name} for ${d.name}`}
                              className={cn(s.state === 'FAILED' && 'bg-destructive/15 text-destructive')}
                              onClick={() => { setNote(''); setPending({ race, driver: d, itemId: s.item.id, itemName: s.item.name }); }}
                            >
                              <X className="h-4 w-4" />
                            </Button>
                          </span>
                        )}
                      </TableCell>
                    ))}
                    <TableCell>
                      {d.failed ? <span className="text-destructive">Failed</span>
                        : d.cleared ? <span className="text-success">Checked</span>
                        : <span className="text-warning">Unchecked</span>}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          ))}
        </div>
      )}

      <PostRaceSection eventId={activeEventId} />

      <Dialog open={pending !== null} onOpenChange={open => { if (!open) setPending(null); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Fail {pending?.itemName} for {pending?.driver.name}</DialogTitle>
            <DialogDescription>Add a note, such as the reading, so the race director can see why.</DialogDescription>
          </DialogHeader>
          <Input aria-label="Note" value={note} maxLength={500} onChange={e => setNote(e.target.value)} />
          <DialogFooter>
            <Button variant="outline" onClick={() => setPending(null)}>Cancel</Button>
            <Button
              variant="destructive"
              disabled={record.isPending}
              onClick={() => pending && submit(pending.race, pending.driver, pending.itemId, 'FAIL', note)}
            >
              Record fail
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </main>
  );
}
