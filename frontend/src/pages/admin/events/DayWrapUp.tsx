// The Results tab of an event that has started (experimental switch dayWrapUp): the end of the day as one checklist
// instead of a toast. It reaches the print centre and the other end-of-day jobs even after the event is completed,
// when race control no longer lists it.
import { Link } from 'react-router-dom';
import { Check, Circle } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { useResultsExports, useRaceHubConnected } from '@/hooks/admin/useResultsExports';
import { useRoles } from '@/hooks/useRoles';
import { formatDateTime } from '@/lib/dates';
import type { EventStatus } from '@/lib/adminApi';

interface Props {
  eventId: number;
  status: EventStatus;
}

function Tick({ done }: { done: boolean }) {
  return done
    ? <Check className="h-4 w-4 text-success" aria-label="Done" />
    : <Circle className="h-4 w-4 text-muted-foreground" aria-label="Still to do" />;
}

/** Whether this event's results reached RaceHub; only an admin can read the export queue, so only they see it. */
function RaceHubLine({ eventId }: { eventId: number }) {
  const connected = useRaceHubConnected();
  const { data } = useResultsExports();
  if (!connected) return null;
  const latest = data?.exports.find(x => x.eventId === eventId && x.status !== 'SUPERSEDED');
  const sent = latest?.status === 'SENT';
  return (
    <li className="flex items-center gap-2">
      <Tick done={sent} />
      <span className="font-medium">Results sent to RaceHub</span>
      <span className="text-muted-foreground">
        {!latest ? 'nothing queued yet' : sent ? `sent ${latest.sentAt ? formatDateTime(latest.sentAt) : ''}`.trim() : latest.status === 'FAILED' ? 'failed, will retry' : 'queued'}
      </span>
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
          <Tick done={status === 'COMPLETED'} />
          <span className="font-medium">Meeting completed</span>
          {status !== 'COMPLETED' && <span className="text-muted-foreground">use Complete Event above when racing is over</span>}
        </li>
        <li className="flex items-center gap-2">
          <Tick done={false} />
          <span className="font-medium">Print results</span>
          <Button asChild size="sm" variant="outline" className="ml-auto">
            <Link to={`/race-control/event/${eventId}/print`}>Open print centre</Link>
          </Button>
        </li>
        <li className="flex items-center gap-2">
          <Tick done={false} />
          <span className="font-medium">Check championship standings</span>
          <Button asChild size="sm" variant="outline" className="ml-auto">
            <Link to="/admin/championships">Championships</Link>
          </Button>
        </li>
        {isAdmin && <RaceHubLine eventId={eventId} />}
        {isAdmin && (
          <li className="flex items-center gap-2">
            <Tick done={false} />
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
