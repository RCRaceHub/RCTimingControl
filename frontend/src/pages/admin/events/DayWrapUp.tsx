// The Results tab of an event that has started (experimental switch dayWrapUp): the end of the day as one checklist
// instead of a toast. It reaches the print centre and the other end-of-day jobs even after the event is completed,
// when race control no longer lists it.
import { Link } from 'react-router-dom';

import { Button } from '@/components/ui/button';
import { ChecklistTick } from '@/components/ChecklistTick';
import { useResultsExports } from '@/hooks/admin/useResultsExports';
import { useRoles } from '@/hooks/useRoles';
import { formatDateTime } from '@/lib/dates';
import type { EventStatus, ResultsExportRowDto } from '@/lib/adminApi';

interface Props {
  eventId: number;
  status: EventStatus;
}

/** What to say about the newest send of this event's results. */
function sendDetail(latest: ResultsExportRowDto | undefined): string {
  if (!latest) return 'nothing queued yet';
  if (latest.status === 'SENT') return latest.sentAt ? `sent ${formatDateTime(latest.sentAt)}` : 'sent';
  return latest.status === 'FAILED' ? 'failed, will retry' : 'queued';
}

/**
 * Whether this event's results reached RaceHub. Only an admin can read the export queue, and a club with no RaceHub
 * key (standalone, or only publishing to a results site) is not shown a RaceHub line at all.
 */
function RaceHubLine({ eventId }: { eventId: number }) {
  const { data } = useResultsExports();
  if (!data || data.keySource === 'NONE') return null;
  // The newest by id, since a correction after a send must not read as sent
  const latest = data.exports
    .filter(x => x.eventId === eventId && x.status !== 'SUPERSEDED')
    .sort((a, b) => b.id - a.id)[0];
  return (
    <li className="flex items-center gap-2">
      <ChecklistTick state={latest?.status === 'SENT' ? 'done' : 'todo'} />
      <span className="font-medium">Results sent to RaceHub</span>
      <span className="text-muted-foreground">{sendDetail(latest)}</span>
      <Button asChild size="sm" variant="outline" className="ml-auto"><Link to="/admin/racehub">Details</Link></Button>
    </li>
  );
}

/** Day wrap-up: completed, print, standings, RaceHub and backup, each with a way to do it. */
export function DayWrapUp({ eventId, status }: Props) {
  const { isAdmin } = useRoles();
  return (
    <section aria-label="Day wrap-up" className="max-w-xl space-y-3">
      <h2 className="text-sm font-semibold">Day wrap-up</h2>
      <ul className="space-y-2 text-sm">
        <li className="flex items-center gap-2">
          <ChecklistTick state={status === 'COMPLETED' ? 'done' : 'todo'} />
          <span className="font-medium">Meeting completed</span>
          {status !== 'COMPLETED' && <span className="text-muted-foreground">use Complete Event above when racing is over</span>}
        </li>
        <li className="flex items-center gap-2">
          <ChecklistTick state="unknown" />
          <span className="font-medium">Print results</span>
          <Button asChild size="sm" variant="outline" className="ml-auto">
            <Link to={`/race-control/event/${eventId}/print`}>Open print centre</Link>
          </Button>
        </li>
        <li className="flex items-center gap-2">
          <ChecklistTick state="unknown" />
          <span className="font-medium">Check championship standings</span>
          <Button asChild size="sm" variant="outline" className="ml-auto">
            <Link to="/admin/championships">Championships</Link>
          </Button>
        </li>
        {isAdmin && <RaceHubLine eventId={eventId} />}
        {isAdmin && (
          <li className="flex items-center gap-2">
            <ChecklistTick state="unknown" />
            <span className="font-medium">Back up the data</span>
            <Button asChild size="sm" variant="outline" className="ml-auto">
              <Link to="/admin/backups">Backups</Link>
            </Button>
          </li>
        )}
      </ul>
      <p className="text-xs text-muted-foreground">
        Lap review for a finished race is on the print centre's heat buttons and on race control.
      </p>
    </section>
  );
}
