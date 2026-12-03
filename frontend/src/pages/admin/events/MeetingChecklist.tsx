// What a meeting still needs before race day, on the event's Overview tab (experimental switch meetingChecklist). A
// Draft event shows nothing else about what is missing, so each line says what is set and takes the official to
// where it is set.
import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';

import { cn } from '@/lib/utils';
import type { EventDetailDto } from '@/lib/adminApi';
import { ChecklistTick } from '@/components/ChecklistTick';
import { useDayPlan } from '@/hooks/admin/useAdminDayPlan';
import { useEntryCountForEvent } from '@/hooks/admin/useAdminEntries';
import { useRoles } from '@/hooks/useRoles';

interface Props {
  event: EventDetailDto;
  /** Opens one of the event page's own tabs. */
  onOpenTab: (tab: 'classes' | 'entries') => void;
}

interface Line {
  state: 'done' | 'todo' | 'unknown';
  label: string;
  detail: string;
  action: ReactNode;
}

/** The meeting checklist card: track, classes, entries and day plan, each with a tick or a way to fix it. */
export function MeetingChecklist({ event, onOpenTab }: Props) {
  const { isAdmin, canRunEvent } = useRoles();
  const { data: plan, isPending: planPending, isError: planFailed } = useDayPlan(event.id);
  const entries = useEntryCountForEvent(event.id, event.classes.map(c => c.id));
  const spans = plan?.days.reduce((sum, d) => sum + d.spans.length, 0) ?? 0;

  const link = (text: string, onClick: () => void) => (
    <button type="button" className="text-primary underline-offset-2 hover:underline" onClick={onClick}>{text}</button>
  );
  const lines: Line[] = [
    {
      state: event.trackId !== null ? 'done' : 'todo',
      label: 'Track',
      detail: event.trackId !== null ? 'chosen' : isAdmin ? 'not chosen, set it below' : 'not chosen',
      action: null,
    },
    {
      state: event.classes.length > 0 ? 'done' : 'todo',
      label: 'Classes',
      detail: event.classes.length > 0 ? `${event.classes.length}` : 'none',
      action: link(event.classes.length > 0 ? 'Edit' : 'Add classes', () => onOpenTab('classes')),
    },
    {
      state: entries.pending || entries.failed ? 'unknown' : entries.count > 0 ? 'done' : 'todo',
      label: 'Entries',
      detail: entries.pending ? '…' : entries.failed ? 'could not load' : entries.count > 0 ? `${entries.count}` : 'none',
      action: link(entries.count > 0 ? 'View' : 'Import or add', () => onOpenTab('entries')),
    },
    {
      state: planPending || planFailed ? 'unknown' : spans > 0 ? 'done' : 'todo',
      label: 'Day plan',
      detail: planPending ? '…' : planFailed ? 'could not load' : spans > 0 ? `${spans} span${spans === 1 ? '' : 's'}` : 'not set',
      action: canRunEvent && (
        <Link className="text-primary underline-offset-2 hover:underline" to={`/admin/events/${event.id}/planner`}>
          {spans > 0 ? 'Open planner' : 'Plan the day'}
        </Link>
      ),
    },
  ];

  return (
    <section aria-label="Meeting checklist" className="mb-4 max-w-md rounded-lg border p-4">
      <h2 className="mb-2 text-sm font-semibold">Meeting checklist</h2>
      <ul className="space-y-1.5 text-sm">
        {lines.map(line => (
          <li key={line.label} className="flex items-center gap-2">
            <ChecklistTick state={line.state} />
            <span className={cn('font-medium', line.state === 'todo' && 'text-muted-foreground')}>{line.label}</span>
            <span className="text-muted-foreground">{line.detail}</span>
            <span className="ml-auto">{line.action}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
