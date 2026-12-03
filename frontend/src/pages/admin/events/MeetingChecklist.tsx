// What a meeting still needs before race day, on the event's Overview tab (experimental switch meetingChecklist). A
// Draft event shows nothing else about what is missing, so each line says what is set and takes the official to
// where it is set.
import { Link } from 'react-router-dom';
import { useQueries } from '@tanstack/react-query';
import { Check, Circle } from 'lucide-react';

import { cn } from '@/lib/utils';
import { adminApi, type EventDetailDto } from '@/lib/adminApi';
import { adminQueryKeys } from '@/hooks/admin/adminQueryKeys';
import { useDayPlan } from '@/hooks/admin/useAdminDayPlan';

interface Props {
  event: EventDetailDto;
  /** Opens one of the event page's own tabs. */
  onOpenTab: (tab: 'overview' | 'classes' | 'entries') => void;
}

interface Line {
  done: boolean;
  label: string;
  detail: string;
  action: React.ReactNode;
}

/** The meeting checklist card: track, classes, entries and day plan, each with a tick or a way to fix it. */
export function MeetingChecklist({ event, onOpenTab }: Props) {
  const { data: plan } = useDayPlan(event.id);
  const entryCounts = useQueries({
    queries: event.classes.map(c => ({
      queryKey: adminQueryKeys.events.entriesForClass(event.id, c.id),
      queryFn: () => adminApi.listEntriesForClass(event.id, c.id),
    })),
  });
  const entries = entryCounts.reduce((sum, q) => sum + (q.data?.filter(e => e.status !== 'WITHDRAWN').length ?? 0), 0);
  const spans = plan?.days.reduce((sum, d) => sum + d.spans.length, 0) ?? 0;

  const link = (text: string, onClick: () => void) => (
    <button type="button" className="text-primary underline-offset-2 hover:underline" onClick={onClick}>{text}</button>
  );
  const lines: Line[] = [
    {
      done: event.trackId !== null,
      label: 'Track',
      detail: event.trackId !== null ? 'chosen' : 'not chosen',
      action: event.trackId === null ? link('Choose below', () => onOpenTab('overview')) : null,
    },
    {
      done: event.classes.length > 0,
      label: 'Classes',
      detail: event.classes.length > 0 ? `${event.classes.length}` : 'none',
      action: link(event.classes.length > 0 ? 'Edit' : 'Add classes', () => onOpenTab('classes')),
    },
    {
      done: entries > 0,
      label: 'Entries',
      detail: entries > 0 ? `${entries}` : 'none',
      action: link(entries > 0 ? 'View' : 'Import or add', () => onOpenTab('entries')),
    },
    {
      done: spans > 0,
      label: 'Day plan',
      detail: spans > 0 ? `${spans} span${spans === 1 ? '' : 's'}` : 'not set',
      action: <Link className="text-primary underline-offset-2 hover:underline" to={`/admin/events/${event.id}/planner`}>
        {spans > 0 ? 'Open planner' : 'Plan the day'}
      </Link>,
    },
  ];

  return (
    <section aria-label="Meeting checklist" className="mb-4 max-w-md rounded-lg border p-4">
      <h2 className="mb-2 text-sm font-semibold">Meeting checklist</h2>
      <ul className="space-y-1.5 text-sm">
        {lines.map(line => (
          <li key={line.label} className="flex items-center gap-2">
            {line.done
              ? <Check className="h-4 w-4 text-success" aria-label="Done" />
              : <Circle className="h-4 w-4 text-muted-foreground" aria-label="Still to do" />}
            <span className={cn('font-medium', !line.done && 'text-muted-foreground')}>{line.label}</span>
            <span className="text-muted-foreground">{line.detail}</span>
            <span className="ml-auto">{line.action}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
