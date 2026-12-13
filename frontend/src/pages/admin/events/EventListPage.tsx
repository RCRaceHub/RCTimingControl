import { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  useReactTable,
  getCoreRowModel,
  getSortedRowModel,
  flexRender,
  createColumnHelper,
  type SortingState,
} from '@tanstack/react-table';
import { Plus, ArrowUpDown, Flag, Search, Upload, CloudUpload } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogFooter,
} from '@/components/ui/dialog';
import { DayTimingLine } from '@/components/DayTimingLine';
import { Badge } from '@/components/ui/badge';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';

import { useAdminEventsList, useCopyMeeting, useCreateAdminEvent } from '@/hooks/admin/useAdminEvents';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useTracksList } from '@/hooks/admin/useAdminTracks';
import { useRoles } from '@/hooks/useRoles';
import { nextSaturday } from '@/lib/copyMeeting';
import type { AdminEventListDto } from '@/lib/adminApi';
import { useHelpContent } from '@/context/HelpContext';
import { EntryManagementHelp } from '@/help/EntryManagementHelp';
import { eventStatusColor, eventStatusLabel } from './eventStatus';
import { formatEventDate } from '@/lib/dates';
import { QueryError } from '@/components/QueryError';
import FindRaceHubEventsDialog from './FindRaceHubEventsDialog';
import { useRaceHubMeeting } from '@/hooks/admin/useRaceHubEvents';
import { useEntryFeedSummaries } from '@/hooks/admin/useEntryFeed';
import { EntryFeedNote } from '@/components/EntryFeedNote';
import { getApiErrorMessage } from '@/lib/errors';
import { useReuploadResults } from '@/hooks/admin/useResultsExports';
import { useConfirm } from '@/components/ConfirmDialog';

const createEventSchema = z.object({
  name: z.string().min(1, 'Name is required'),
  eventDate: z.string().min(1, 'Date is required'),
});
type CreateEventFormValues = z.infer<typeof createEventSchema>;

const columnHelper = createColumnHelper<AdminEventListDto>();

export default function EventListPage() {
  const navigate = useNavigate();
  const [sorting, setSorting] = useState<SortingState>([]);
  const [createOpen, setCreateOpen] = useState(false);
  const [raceHubOpen, setRaceHubOpen] = useState(false);
  const raceHubMeeting = useRaceHubMeeting();
  const reupload = useReuploadResults();
  const { confirm, dialog: confirmDialog } = useConfirm();
  const fileInput = useRef<HTMLInputElement>(null);

  useHelpContent(EntryManagementHelp);

  const { data: events, isLoading, isError, refetch } = useAdminEventsList();
  const { data: feedSummaries } = useEntryFeedSummaries();
  const createEvent = useCreateAdminEvent();
  const copyMeeting = useExperimentFlag('copyMeeting');
  const copyEvent = useCopyMeeting();
  const { data: tracks = [] } = useTracksList();
  // Experimental create form: the track, and a previous meeting to copy the classes and day plan from
  const [trackId, setTrackId] = useState('');
  const [sourceId, setSourceId] = useState('');
  const { isAdmin } = useRoles();

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<CreateEventFormValues>({
    resolver: zodResolver(createEventSchema),
  });

  const columns = [
    columnHelper.accessor('name', {
      header: 'Name',
      cell: info => (
        <div className="space-y-1">
          <button
            className="text-left font-medium hover:underline text-primary"
            onClick={() => navigate(`/admin/events/${info.row.original.id}`)}
          >
            {info.getValue()}
          </button>
          <div>
            <EntryFeedNote
              eventId={info.row.original.id}
              feed={feedSummaries?.find(f => f.eventId === info.row.original.id)}
            />
          </div>
        </div>
      ),
    }),
    columnHelper.accessor('eventDate', {
      header: ({ column }) => (
        <Button
          variant="ghost"
          size="sm"
          className="-ml-3"
          onClick={() => column.toggleSorting(column.getIsSorted() === 'asc')}
        >
          Date
          <ArrowUpDown className="ml-2 h-3 w-3" />
        </Button>
      ),
      cell: info => formatEventDate(info.getValue()),
    }),
    columnHelper.accessor('status', {
      header: 'Status',
      cell: info => {
        const status = info.getValue();
        return (
          <div className="space-y-1">
            <Badge className={eventStatusColor[status]}>
              {eventStatusLabel[status]}
            </Badge>
            {status === 'IN_PROGRESS' && <div><DayTimingLine eventId={info.row.original.id} /></div>}
          </div>
        );
      },
    }),
    columnHelper.accessor('trackName', {
      header: 'Track',
      cell: info => info.getValue() ?? <span className="text-muted-foreground">—</span>,
    }),
    columnHelper.display({
      id: 'actions',
      cell: info => {
        const event = info.row.original;
        const canReupload = isAdmin && event.fromRaceHub && (event.status === 'IN_PROGRESS' || event.status === 'COMPLETED');
        return (
          <div className="flex justify-end gap-2">
            {canReupload && (
              <Button
                variant="outline"
                size="sm"
                className="gap-1.5"
                disabled={reupload.isPending}
                onClick={e => {
                  e.stopPropagation();
                  void reuploadResults(event);
                }}
              >
                <CloudUpload className="h-3 w-3" />
                Re-upload
              </Button>
            )}
            {event.status === 'IN_PROGRESS' && (
              <Button
                variant="outline"
                size="sm"
                onClick={e => {
                  e.stopPropagation();
                  navigate(`/race-control/event/${event.id}`);
                }}
                className="gap-1.5"
              >
                <Flag className="h-3 w-3" />
                Race Control
              </Button>
            )}
          </div>
        );
      },
    }),
  ];

  /** Asks, then queues the event's results for RaceHub again. Safe to repeat: RaceHub keeps the newest. */
  async function reuploadResults(event: AdminEventListDto) {
    const ok = await confirm({
      title: `Re-upload ${event.name} to RaceHub?`,
      description: 'Every race result for this event is sent to RaceHub again. RaceHub keeps the newest copy, so sending twice does no harm.',
      confirmLabel: 'Re-upload',
    });
    if (!ok) return;
    reupload.mutate(event.id, {
      onSuccess: () => toast.success('Queued for RaceHub. Progress shows under RaceHub.'),
      onError: err => toast.error(getApiErrorMessage(err, 'Could not queue the results.')),
    });
  }

  const table = useReactTable({
    data: events ?? [],
    columns,
    state: { sorting },
    onSortingChange: setSorting,
    getCoreRowModel: getCoreRowModel(),
    getSortedRowModel: getSortedRowModel(),
  });

  /** Reads an Entry Export, finds or creates its event, then opens that event with the file ready to preview. */
  async function importFromFile(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    let parsed: unknown;
    try {
      parsed = JSON.parse(await file.text());
    } catch {
      toast.error('This file is not valid JSON.');
      return;
    }
    try {
      const meeting = await raceHubMeeting.mutateAsync(parsed);
      if (meeting.created) toast.success(`Created the event ${meeting.name} from the file.`);
      navigate(`/admin/events/${meeting.eventId}`, { state: { importDocument: parsed } });
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Could not make an event from this file.'));
    }
  }

  function openCreate() {
    reset({ name: '', eventDate: copyMeeting ? nextSaturday(new Date()) : '' });
    setTrackId('');
    setSourceId('');
    setCreateOpen(true);
  }

  async function onCopySubmit(values: CreateEventFormValues) {
    try {
      const result = await copyEvent.mutateAsync({
        name: values.name, eventDate: values.eventDate, sourceEventId: Number(sourceId),
        trackId: trackId ? Number(trackId) : null,
      });
      const problems = [
        result.skippedClasses > 0 ? `${result.skippedClasses} class(es) could not be copied` : null,
        result.planSaved ? null : 'the day plan could not be copied',
      ].filter(Boolean);
      if (problems.length > 0) {
        toast.warning(`Event created, but ${problems.join(' and ')}. Check the Classes tab and the planner.`);
      } else {
        toast.success('Event created from the previous meeting');
      }
      setCreateOpen(false);
      navigate(`/admin/events/${result.eventId}`);
    } catch (err) {
      const createdId = (err as { createdEventId?: number }).createdEventId;
      toast.error(getApiErrorMessage(err, 'The event could not be copied.'));
      if (createdId !== undefined) {
        // The event was made before the failure, so open it rather than leave it to be found in the list
        setCreateOpen(false);
        navigate(`/admin/events/${createdId}`);
      }
    }
  }

  async function onCreateSubmit(values: CreateEventFormValues) {
    if (copyMeeting && sourceId) return onCopySubmit(values);
    try {
      await createEvent.mutateAsync({
        name: values.name,
        eventDate: values.eventDate,
        // The track is picked on the event's own page, or here with the copyMeeting switch on
        trackId: copyMeeting && trackId ? Number(trackId) : null,
      });
      toast.success('Event created');
      setCreateOpen(false);
      reset();
    } catch {
      toast.error('Event could not be created. Check your connection and try again.');
    }
  }

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-3 mb-6">
        <h1 className="text-2xl font-semibold">Events</h1>
        {isAdmin && (
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setRaceHubOpen(true)}>
              <Search className="h-4 w-4 mr-1" />
              Find RaceHub events
            </Button>
            <Button variant="outline" onClick={() => fileInput.current?.click()} disabled={raceHubMeeting.isPending}>
              <Upload className="h-4 w-4 mr-1" />
              Import entries from a file
            </Button>
            <input
              ref={fileInput}
              type="file"
              accept=".json,application/json"
              className="hidden"
              aria-label="Entry Export file"
              onChange={e => void importFromFile(e)}
            />
            <Button onClick={() => openCreate()}>
              <Plus className="h-4 w-4 mr-1" />
              Create Event
            </Button>
          </div>
        )}
      </div>

      {isError && (
        <QueryError variant="banner" message="Failed to load events." onRetry={refetch} />
      )}

      {isLoading ? (
        <div className="space-y-2">
          {[...Array(5)].map((_, i) => (
            <div key={i} className="h-12 rounded-lg bg-muted animate-pulse" />
          ))}
        </div>
      ) : events && events.length === 0 ? (
        <div className="flex flex-col items-center justify-center py-20 text-center">
          <h2 className="text-xl font-semibold mb-2">No events yet</h2>
          <p className="text-muted-foreground text-sm mb-6">
            {isAdmin ? 'Create your first event to get started.' : 'An admin has not created any events yet.'}
          </p>
          {isAdmin && (
            <Button onClick={() => openCreate()}>
              <Plus className="h-4 w-4 mr-1" />
              Create Event
            </Button>
          )}
        </div>
      ) : (
        <div className="rounded-lg border">
          <Table>
            <TableHeader>
              {table.getHeaderGroups().map(headerGroup => (
                <TableRow key={headerGroup.id}>
                  {headerGroup.headers.map(header => (
                    <TableHead key={header.id} style={{ width: header.getSize() }}>
                      {header.isPlaceholder
                        ? null
                        : flexRender(header.column.columnDef.header, header.getContext())}
                    </TableHead>
                  ))}
                </TableRow>
              ))}
            </TableHeader>
            <TableBody>
              {table.getRowModel().rows.map(row => (
                <TableRow key={row.id}>
                  {row.getVisibleCells().map(cell => (
                    <TableCell key={cell.id}>
                      {flexRender(cell.column.columnDef.cell, cell.getContext())}
                    </TableCell>
                  ))}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      {confirmDialog}
      <FindRaceHubEventsDialog open={raceHubOpen} onOpenChange={setRaceHubOpen} />

      <Dialog open={createOpen} onOpenChange={setCreateOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Create Event</DialogTitle>
          </DialogHeader>
          <form onSubmit={handleSubmit(onCreateSubmit)} className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="name">Event Name</Label>
              <Input id="name" {...register('name')} placeholder="e.g. Round 3 — Buggy" />
              {errors.name && (
                <p className="text-xs text-destructive">{errors.name.message}</p>
              )}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="eventDate">Date</Label>
              <Input id="eventDate" type="date" {...register('eventDate')} />
              {errors.eventDate && (
                <p className="text-xs text-destructive">{errors.eventDate.message}</p>
              )}
            </div>
            {copyMeeting && (
              <>
                <div className="space-y-1.5">
                  <Label htmlFor="trackId">Track</Label>
                  <select id="trackId" className="w-full rounded border bg-background px-2 py-1.5 text-sm"
                    value={trackId} onChange={e => setTrackId(e.target.value)}>
                    <option value="">{sourceId ? 'Same as the previous meeting' : 'Choose later'}</option>
                    {tracks.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
                  </select>
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="sourceId">Start from</Label>
                  <select id="sourceId" className="w-full rounded border bg-background px-2 py-1.5 text-sm"
                    value={sourceId} onChange={e => setSourceId(e.target.value)}>
                    <option value="">Blank</option>
                    {[...(events ?? [])].sort((a, b) => b.eventDate.localeCompare(a.eventDate)).map(e => (
                      <option key={e.id} value={e.id}>{e.name} ({formatEventDate(e.eventDate)})</option>
                    ))}
                  </select>
                  {sourceId && (
                    <p className="text-xs text-muted-foreground">
                      Copies the classes, their formats and the day plan. Not entries or results.
                    </p>
                  )}
                </div>
              </>
            )}
            <DialogFooter>
              <Button type="submit" disabled={isSubmitting || createEvent.isPending || copyEvent.isPending}>
                {createEvent.isPending || copyEvent.isPending ? 'Creating…' : 'Create Event'}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>
    </div>
  );
}
