import { useRef, useState } from 'react';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { ArrowLeft, Loader2 } from 'lucide-react';
import { useForm, Controller } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { DayTimingLine } from '@/components/DayTimingLine';
import { Badge } from '@/components/ui/badge';
import { Tabs, TabsList, TabsTrigger, TabsContent } from '@/components/ui/tabs';
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';

import {
  useAdminEventDetail,
  useUpdateAdminEvent,
  useTransitionEvent,
} from '@/hooks/admin/useAdminEvents';
import { useTracksList } from '@/hooks/admin/useAdminTracks';
import { useEntryFeed } from '@/hooks/admin/useEntryFeed';
import { EntryFeedNote } from '@/components/EntryFeedNote';
import type { EventStatus } from '@/lib/adminApi';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useRoles } from '@/hooks/useRoles';
import { useHelpContent } from '@/context/HelpContext';
import { EventManagementHelp } from '@/help/EventManagementHelp';
import { MeetingChecklist } from './MeetingChecklist';
import { DayWrapUp } from './DayWrapUp';
import EventClassSection from './EventClassSection';
import EntryListSection from './EntryListSection';
import RaceHubImportDialog from './RaceHubImportDialog';
import CsvImportDialog from './CsvImportDialog';
import EntryFeedSection from './EntryFeedSection';
import EventSponsorsSection from './EventSponsorsSection';
import DownloadResultsButton from './DownloadResultsButton';
import { eventStatusColor, eventStatusLabel } from './eventStatus';
import { offeredTransitions, startMeetingPath, startNeedsEntriesWarning, transitionLabelFor } from './eventTransitions';
import { formatDateTime, formatEventDate } from '@/lib/dates';
import { getApiErrorMessage, getApiErrorStatus } from '@/lib/errors';
import { QueryError } from '@/components/QueryError';

// Keyed by the status the event moves to
const transitionLabel: Record<EventStatus, string> = {
  DRAFT: 'Re-open as Draft',
  PUBLISHED: 'Publish Event',
  OPEN: 'Open Entries',
  ENTRIES_CLOSED: 'Close Entries',
  IN_PROGRESS: 'Start Event',
  COMPLETED: 'Complete Event',
};

const isDestructiveTransition = (target: EventStatus): boolean =>
  target === 'ENTRIES_CLOSED';

const isSecondaryTransition = (target: EventStatus): boolean =>
  target === 'DRAFT';

type ConfirmCopy = { title: string; body: string; confirmLabel: string; destructive: boolean };

// Keyed by the status the event moves to
const transitionConfirmCopy: Partial<Record<EventStatus, ConfirmCopy>> = {
  DRAFT: {
    title: 'Re-open as Draft?',
    body: 'This will unpublish the event. It will no longer be on the public schedule until re-published.',
    confirmLabel: 'Re-open as Draft',
    destructive: false,
  },
  ENTRIES_CLOSED: {
    title: 'Close entries?',
    body: 'The public schedule will show entries as closed. Entries already made are not affected, and you can still import entries or add walk-ins.',
    confirmLabel: 'Close Entries',
    destructive: true,
  },
  COMPLETED: {
    title: 'Mark event as completed?',
    body: 'This will finalise the event. Results will be published once race data is available.',
    confirmLabel: 'Complete Event',
    destructive: false,
  },
};

// A RaceHub meeting that has never had entries imported is started only after the official has seen this
const startWithoutEntriesCopy: ConfirmCopy = {
  title: 'Start without any RaceHub entries?',
  body: 'No entries have been imported from RaceHub for this meeting yet. Entries are fetched every few minutes, or you can import them from the Entries tab. You can also start now and add walk-ins.',
  confirmLabel: 'Start meeting',
  destructive: false,
};

const editEventSchema = z.object({
  name: z.string().min(1, 'Name is required'),
  eventDate: z.string().min(1, 'Date is required'),
  trackId: z.number().nullable(),
});
type EditEventFormValues = z.infer<typeof editEventSchema>;

export default function EventDetailPage() {
  const { id: idParam } = useParams<{ id: string }>();
  const id = Number(idParam);
  const navigate = useNavigate();
  // "Import entries from a file" on the Events page makes the event, then brings its file here to be previewed
  const locationState = useLocation().state as { importDocument?: unknown; openTab?: string } | null;
  const startDocument = locationState?.importDocument;
  // "Find RaceHub events" takes an event and sends the official to the Entries tab, where a fetched file waits
  const startTab = startDocument !== undefined || locationState?.openTab === 'entries' ? 'entries' : 'overview';

  useHelpContent(EventManagementHelp);

  const { data, isLoading, isError, refetch } = useAdminEventDetail(id);
  const { data: entryFeed } = useEntryFeed(id);
  const updateEvent = useUpdateAdminEvent(id);
  const transitionMutation = useTransitionEvent(id);
  const { data: tracks = [] } = useTracksList();
  const { isAdmin, canRunEvent } = useRoles();
  const startMeetingButton = useExperimentFlag('startMeetingButton');
  const meetingChecklist = useExperimentFlag('meetingChecklist');
  const dayWrapUp = useExperimentFlag('dayWrapUp');
  const [tab, setTab] = useState(startTab);
  const [starting, setStarting] = useState(false);
  const startingRef = useRef(false);

  const [transitionTarget, setTransitionTarget] = useState<EventStatus | null>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [importOpen, setImportOpen] = useState(startDocument !== undefined);
  const [csvImportOpen, setCsvImportOpen] = useState(false);

  const {
    register,
    handleSubmit,
    control,
    formState: { errors, isDirty, isSubmitting },
    reset,
  } = useForm<EditEventFormValues>({
    resolver: zodResolver(editEventSchema),
    values: data
      ? { name: data.name, eventDate: data.eventDate, trackId: data.trackId ?? null }
      : undefined,
  });

  function confirmCopyFor(target: EventStatus): ConfirmCopy | null {
    if (data && startNeedsEntriesWarning(target, data)) return startWithoutEntriesCopy;
    return transitionConfirmCopy[target] ?? null;
  }

  function requestTransition(target: EventStatus) {
    setTransitionTarget(target);
    if (confirmCopyFor(target)) {
      setConfirmOpen(true);
    } else {
      void fireTransition(target);
    }
  }

  async function fireTransition(target: EventStatus) {
    try {
      await transitionMutation.mutateAsync(target);
      toast.success(`Event is now ${eventStatusLabel[target]}`);
    } catch (err) {
      if (getApiErrorStatus(err) === 409) {
        void refetch();
        toast.error('This transition is no longer valid. Refresh the page to see the current event status.');
      } else {
        toast.error(getApiErrorMessage(err, 'Event could not be updated. Check your connection and try again.'));
      }
    }
  }

  /** Experimental one-click start: publishes, opens, closes entries and starts, stopping at the first refusal. */
  async function startMeetingNow(path: EventStatus[]) {
    if (startingRef.current) return;
    startingRef.current = true;
    setStarting(true);
    try {
      for (const target of path) await transitionMutation.mutateAsync(target);
      toast.success('Meeting started');
    } catch (err) {
      void refetch();
      toast.error(getApiErrorMessage(err, 'The meeting could not be started. It may be part way there; check its status.'));
    } finally {
      startingRef.current = false;
      setStarting(false);
    }
  }

  async function confirmTransition() {
    if (!transitionTarget) return;
    setConfirmOpen(false);
    await fireTransition(transitionTarget);
    setTransitionTarget(null);
  }

  async function onEditSubmit(values: EditEventFormValues) {
    try {
      await updateEvent.mutateAsync({
        name: values.name,
        eventDate: values.eventDate,
        trackId: values.trackId,
      });
      toast.success('Event details saved');
      reset(values);
    } catch {
      toast.error('Could not save event details. Check your connection and try again.');
    }
  }

  if (isLoading) {
    return (
      <div className="flex items-center justify-center py-20">
        <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" />
      </div>
    );
  }

  if (isError || !data) {
    return (
      <QueryError variant="page" message="Failed to load event." onRetry={refetch}>
        <Button variant="ghost" onClick={() => navigate('/admin/events')}>
          <ArrowLeft className="h-4 w-4 mr-1" />
          Back to Events
        </Button>
      </QueryError>
    );
  }

  const validNextStatuses = offeredTransitions(data);
  const quickStartPath = startMeetingButton && canRunEvent ? startMeetingPath(data) : [];
  const confirmCopy = transitionTarget ? confirmCopyFor(transitionTarget) : null;
  const canEditDetails = data.status === 'DRAFT';
  // The track can still be picked once the meeting has started: only a completed event is closed to it
  const canEditTrack = data.status !== 'COMPLETED';
  const hasResults = data.status === 'IN_PROGRESS' || data.status === 'COMPLETED';
  const showResultsTab = dayWrapUp && hasResults;
  const trackName = tracks.find(t => t.id === data.trackId)?.name ?? null;

  return (
    <div>
      <Button
        variant="ghost"
        size="sm"
        className="mb-4 -ml-1"
        onClick={() => navigate('/admin/events')}
      >
        <ArrowLeft className="h-4 w-4 mr-1" />
        Events
      </Button>

      <div className="flex flex-col sm:flex-row sm:items-center gap-3 mb-6">
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-3 flex-wrap">
            <h1 className="text-2xl font-semibold truncate">{data.name}</h1>
            <Badge className={eventStatusColor[data.status]}>{eventStatusLabel[data.status]}</Badge>
          </div>
          <p className="text-sm text-muted-foreground mt-1">
            {formatEventDate(data.eventDate, 'long')}
            {trackName && <span> · {trackName}</span>}
          </p>
          {data.status === 'IN_PROGRESS' && <DayTimingLine eventId={id} />}
          <div className="mt-1">
            <EntryFeedNote eventId={data.id} feed={entryFeed} />
          </div>
        </div>

        <div className="flex gap-2 flex-wrap">
          <Button variant="outline" onClick={() => navigate(`/admin/events/${data.id}/planner`)}>
            Plan the day
          </Button>
          {hasResults && <DownloadResultsButton eventId={id} />}
          {quickStartPath.length > 0 && (
            <Button size="sm" disabled={starting} onClick={() => void startMeetingNow(quickStartPath)}>
              {starting && <Loader2 className="h-4 w-4 mr-1 animate-spin" />}
              Start meeting
            </Button>
          )}
          {canRunEvent && validNextStatuses.map(target => (
            <Button
              key={target}
              variant={
                isDestructiveTransition(target)
                  ? 'destructive'
                  : isSecondaryTransition(target)
                  ? 'outline'
                  : 'default'
              }
              size="sm"
              disabled={transitionMutation.isPending || starting}
              onClick={() => requestTransition(target)}
            >
              {transitionMutation.isPending && (
                <Loader2 className="h-4 w-4 mr-1 animate-spin" />
              )}
              {transitionLabelFor(target, data, transitionLabel)}
            </Button>
          ))}
        </div>
      </div>

      <Tabs value={tab === 'results' && !showResultsTab ? 'overview' : tab} onValueChange={setTab}>
        <TabsList>
          <TabsTrigger value="overview">Overview</TabsTrigger>
          <TabsTrigger value="classes">Classes ({data.classes.length})</TabsTrigger>
          <TabsTrigger value="entries">Entries</TabsTrigger>
          <TabsTrigger value="sponsors">Sponsors</TabsTrigger>
          {showResultsTab && <TabsTrigger value="results">Results</TabsTrigger>}
        </TabsList>

        <TabsContent value="overview" className="mt-4">
          {meetingChecklist && data.status !== 'COMPLETED' && (
            <MeetingChecklist event={data} onOpenTab={setTab} />
          )}
          <form onSubmit={handleSubmit(onEditSubmit)} className="space-y-4 max-w-md">
            {/* A disabled fieldset greys out every control inside it: only an admin changes event details (#132) */}
            <fieldset disabled={!isAdmin} className="space-y-4 min-w-0 border-0 p-0 m-0">
            <div className="space-y-1.5">
              <Label htmlFor="ov-name">Event Name</Label>
              <Input
                id="ov-name"
                {...register('name')}
                disabled={!canEditDetails}
                aria-describedby={errors.name ? 'ov-name-err' : undefined}
              />
              {errors.name && (
                <p id="ov-name-err" className="text-xs text-destructive">{errors.name.message}</p>
              )}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="ov-date">Date</Label>
              <Input
                id="ov-date"
                type="date"
                {...register('eventDate')}
                disabled={!canEditDetails}
              />
              {errors.eventDate && (
                <p className="text-xs text-destructive">{errors.eventDate.message}</p>
              )}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="ov-track">Track</Label>
              <Controller
                name="trackId"
                control={control}
                render={({ field }) => (
                  <Select
                    disabled={!canEditTrack || tracks.length === 0}
                    value={field.value != null ? String(field.value) : 'none'}
                    onValueChange={val => field.onChange(val === 'none' ? null : Number(val))}
                  >
                    <SelectTrigger id="ov-track">
                      <SelectValue placeholder="No track assigned" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="none">No track assigned</SelectItem>
                      {tracks.map(t => (
                        <SelectItem key={t.id} value={String(t.id)}>
                          {t.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              />
            </div>
            {!isAdmin ? (
              <p className="text-xs text-muted-foreground">Only an admin can change event details.</p>
            ) : (
              <>
                {canEditTrack && (
                  <Button type="submit" disabled={!isDirty || isSubmitting || updateEvent.isPending}>
                    {updateEvent.isPending ? 'Saving…' : 'Save Event Details'}
                  </Button>
                )}
                {!canEditDetails && (
                  <p className="text-xs text-muted-foreground">
                    {canEditTrack
                      ? 'The meeting has started, so only the track can still be changed.'
                      : 'A completed event can no longer be changed.'}
                  </p>
                )}
              </>
            )}
            </fieldset>
          </form>
        </TabsContent>

        <TabsContent value="classes" className="mt-4">
          <EventClassSection eventId={id} classes={data.classes} />
        </TabsContent>

        <TabsContent value="results" className="mt-4">
          <DayWrapUp eventId={id} status={data.status} />
        </TabsContent>

        <TabsContent value="sponsors" className="mt-4">
          <EventSponsorsSection eventId={id} canEdit={canRunEvent} />
        </TabsContent>

        <TabsContent value="entries" className="mt-4 space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center gap-2 rounded-lg border px-4 py-3">
            <p className="flex-1 text-sm text-muted-foreground" data-testid="racehub-last-import">
              {data.racehubLastImportAt ? (
                <>
                  Last imported from RaceHub{' '}
                  {formatDateTime(data.racehubLastImportAt)}
                  {data.racehubLastRevision != null && <> (revision {data.racehubLastRevision})</>}
                </>
              ) : (
                'Not imported from RaceHub yet.'
              )}
            </p>
            {isAdmin && (
              <>
                <Button size="sm" variant="outline" onClick={() => setImportOpen(true)}>
                  Import entries from RaceHub
                </Button>
                <Button size="sm" variant="outline" onClick={() => setCsvImportOpen(true)}>
                  Import from a CSV file
                </Button>
              </>
            )}
          </div>
          <EntryFeedSection eventId={id} classes={data.classes} />
          <EntryListSection eventId={id} classes={data.classes} />
          <RaceHubImportDialog
            eventId={id}
            classes={data.classes}
            open={importOpen}
            onOpenChange={setImportOpen}
            initialDocument={startDocument}
          />
          <CsvImportDialog
            eventId={id}
            classes={data.classes}
            open={csvImportOpen}
            onOpenChange={setCsvImportOpen}
          />
        </TabsContent>
      </Tabs>

      {confirmCopy && (
        <Dialog open={confirmOpen} onOpenChange={setConfirmOpen}>
          <DialogContent>
            <DialogHeader>
              <DialogTitle>{confirmCopy.title}</DialogTitle>
              <DialogDescription>{confirmCopy.body}</DialogDescription>
            </DialogHeader>
            <DialogFooter>
              <Button variant="outline" onClick={() => setConfirmOpen(false)}>Cancel</Button>
              <Button
                variant={confirmCopy.destructive ? 'destructive' : 'default'}
                onClick={() => void confirmTransition()}
                disabled={transitionMutation.isPending || starting}
              >
                {transitionMutation.isPending ? (
                  <Loader2 className="h-4 w-4 mr-1 animate-spin" />
                ) : null}
                {confirmCopy.confirmLabel}
              </Button>
            </DialogFooter>
          </DialogContent>
        </Dialog>
      )}
    </div>
  );
}
