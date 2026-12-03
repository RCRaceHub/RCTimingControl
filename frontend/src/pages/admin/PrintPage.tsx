// One Print page in the admin menu (experimental switch printPage): every event, finished ones included, with its
// print centre, plus the guides. Race control's picker lists only events in progress, so a completed event's sheets
// could not be reached from the menus.
import { Link } from 'react-router-dom';
import { Printer } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { QueryError } from '@/components/QueryError';
import { useAdminEventsList } from '@/hooks/admin/useAdminEvents';
import { eventStatusLabel } from './events/eventStatus';
import { formatEventDate } from '@/lib/dates';
import { useRoles } from '@/hooks/useRoles';

export default function PrintPage() {
  const { canRunEvent } = useRoles();
  const { data: events, isLoading, isError, refetch } = useAdminEventsList();
  // Newest first, and only events that have begun can have results
  const started = (events ?? [])
    .filter(e => e.status === 'IN_PROGRESS' || e.status === 'COMPLETED')
    .sort((a, b) => b.eventDate.localeCompare(a.eventDate));

  return (
    <div className="max-w-2xl space-y-6">
      <header>
        <h1 className="flex items-center gap-2 text-xl font-semibold">
          <Printer className="h-5 w-5" aria-hidden="true" /> Print
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">Results sheets for any event that has raced, and the printable guides.</p>
      </header>

      <section aria-label="Event results" className="space-y-2">
        <h2 className="font-semibold">Event results</h2>
        {isLoading && <p className="text-sm text-muted-foreground">Loading…</p>}
        {isError && <QueryError message="Could not load the events." variant="inline" onRetry={() => refetch()} />}
        {!isLoading && !isError && started.length === 0 && (
          <p className="text-sm text-muted-foreground">No event has started racing yet.</p>
        )}
        <ul className="space-y-1">
          {started.map(e => (
            <li key={e.id} className="flex items-center gap-3 rounded border px-3 py-2 text-sm">
              <span className="font-medium">{e.name}</span>
              <span className="text-muted-foreground">{formatEventDate(e.eventDate)} · {eventStatusLabel[e.status]}</span>
              <Button asChild size="sm" variant="outline" className="ml-auto">
                <Link to={`/race-control/event/${e.id}/print`}>Print centre</Link>
              </Button>
            </li>
          ))}
        </ul>
      </section>

      <section aria-label="Guides" className="space-y-2">
        <h2 className="font-semibold">Championships, practice and guides</h2>
        <div className="flex flex-wrap gap-2">
          <Button asChild size="sm" variant="outline"><Link to="/admin/championships">Championship standings</Link></Button>
          {canRunEvent && (
            <Button asChild size="sm" variant="outline"><Link to="/race-control/practice/day">Practice day view</Link></Button>
          )}
          <Button asChild size="sm" variant="outline"><Link to="/print/meeting-guide" target="_blank">Meeting guide</Link></Button>
          <Button asChild size="sm" variant="outline"><Link to="/print/admin-guide" target="_blank">Admin guide</Link></Button>
        </div>
      </section>
    </div>
  );
}
