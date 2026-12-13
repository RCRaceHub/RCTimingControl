import { useAdminEventsList } from '@/hooks/admin/useAdminEvents';

/** The events a practice session can take its entries from: not finished, and the ones in progress first. */
export function usePracticeEventChoices() {
  const { data: events } = useAdminEventsList();
  const open = (events ?? []).filter((e) => e.status !== 'COMPLETED' && e.status !== 'DRAFT');
  const inProgress = open.filter((e) => e.status === 'IN_PROGRESS');
  return {
    inProgress,
    others: open.filter((e) => e.status !== 'IN_PROGRESS'),
    /** The event to preselect: the one event in progress today, if there is exactly one */
    defaultEventId: inProgress.length === 1 ? inProgress[0].id : null,
  };
}
