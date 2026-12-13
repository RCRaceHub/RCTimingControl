import { useAdminEventsList } from '@/hooks/admin/useAdminEvents';
import { usePracticeEventChoices } from '@/hooks/race-control/usePracticeEventChoices';
import { formatEventDate } from '@/lib/dates';

interface PracticeEventSelectProps {
  id: string;
  value: number | null;
  onChange: (eventId: number | null) => void;
  disabled?: boolean;
}

/** Picks the event whose entries name the cars of a practice session, or none. */
export function PracticeEventSelect({ id, value, onChange, disabled }: PracticeEventSelectProps) {
  const { inProgress, others } = usePracticeEventChoices();
  const { data: allEvents } = useAdminEventsList();
  // The session's own event stays selectable even when finished or a draft, so the box never misreports it
  const current = value !== null && ![...inProgress, ...others].some((e) => e.id === value)
    ? allEvents?.find((e) => e.id === value)
    : undefined;
  const label = (e: { name: string; eventDate: string }) => `${e.name} (${formatEventDate(e.eventDate)})`;
  return (
    <select
      id={id}
      disabled={disabled}
      className="h-9 w-full rounded-md border border-input bg-background px-2 text-sm"
      value={value ?? ''}
      onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}
    >
      <option value="">No event</option>
      {current && <option value={current.id}>{label(current)}</option>}
      {inProgress.length > 0 && (
        <optgroup label="In progress">
          {inProgress.map((e) => <option key={e.id} value={e.id}>{label(e)}</option>)}
        </optgroup>
      )}
      {others.length > 0 && (
        <optgroup label="Other events">
          {others.map((e) => <option key={e.id} value={e.id}>{label(e)}</option>)}
        </optgroup>
      )}
    </select>
  );
}
