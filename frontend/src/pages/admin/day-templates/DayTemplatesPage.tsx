import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Trash2, CalendarCheck } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { QueryError } from '@/components/QueryError';
import PageLoading from '@/components/PageLoading';
import { useConfirm } from '@/components/ConfirmDialog';
import { useRoles } from '@/hooks/useRoles';
import { useExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { useAdminEventsList } from '@/hooks/admin/useAdminEvents';
import {
  useApplyDayTemplate,
  useDayTemplates,
  useDeleteDayTemplate,
  useSaveDayTemplate,
  useUpdateDayTemplate,
} from '@/hooks/admin/useAdminDayTemplates';
import { getApiErrorData } from '@/lib/errors';
import type { AdminEventListDto, DayTemplateDto } from '@/lib/adminApi';

function errorText(error: unknown, fallback: string) {
  return getApiErrorData(error)?.detail ?? fallback;
}

/** A plain select of events, for saving from and applying to. */
function EventSelect({ id, events, value, onChange }: {
  id: string;
  events: AdminEventListDto[];
  value: number | null;
  onChange: (id: number | null) => void;
}) {
  return (
    <select
      id={id}
      className="w-full rounded border bg-background px-2 py-1.5 text-sm"
      value={value ?? ''}
      onChange={e => onChange(e.target.value ? Number(e.target.value) : null)}
    >
      <option value="">Choose an event</option>
      {events.map(ev => <option key={ev.id} value={ev.id}>{ev.name} ({ev.eventDate})</option>)}
    </select>
  );
}

/**
 * The club's day templates (#871), an experimental part of the day planner (#886): save an event's day plan as a
 * template, start another event's plan from one, rename and delete. Director or admin changes them; a referee only
 * reads. Needs no RaceHub.
 */
export default function DayTemplatesPage() {
  const settings = useExperimentalSettings();
  const templates = useDayTemplates();
  const events = useAdminEventsList();
  const save = useSaveDayTemplate();
  const update = useUpdateDayTemplate();
  const remove = useDeleteDayTemplate();
  const apply = useApplyDayTemplate();
  const { isAdmin, canRunEvent } = useRoles();
  const { confirm, dialog: confirmDialog } = useConfirm();

  const [saveEventId, setSaveEventId] = useState<number | null>(null);
  const [saveName, setSaveName] = useState('');
  const [saveDescription, setSaveDescription] = useState('');
  const [applyTarget, setApplyTarget] = useState<DayTemplateDto | null>(null);
  const [applyEventId, setApplyEventId] = useState<number | null>(null);
  const [renameTarget, setRenameTarget] = useState<DayTemplateDto | null>(null);
  const [renameName, setRenameName] = useState('');
  const [renameDescription, setRenameDescription] = useState('');

  if (settings.isLoading || templates.isLoading) return <PageLoading />;
  if (settings.isError) {
    return <QueryError variant="page" message="Could not load the experimental settings." onRetry={settings.refetch} />;
  }
  if (settings.data?.dayPlanner !== true) {
    return (
      <p className="max-w-xl text-muted-foreground">
        Day templates are part of the experimental Day planner, which is switched off. An admin can switch it on
        under Experimental.
      </p>
    );
  }
  if (templates.isError || !templates.data) {
    return <QueryError variant="page" message="Could not load the day templates." onRetry={templates.refetch} />;
  }
  const eventList = events.data ?? [];

  async function submitSave() {
    if (saveEventId === null) return;
    const name = saveName.trim();
    // Saving over a template of the same name replaces it, so ask first rather than leave near-duplicates
    const existing = templates.data?.find(t => t.name.toLowerCase() === name.toLowerCase());
    if (existing) {
      const replace = await confirm({
        title: `Replace ${existing.name}?`,
        description: 'A template with this name exists. Its plan is replaced by this event\'s plan. Plans already made from it are not changed.',
        confirmLabel: 'Replace',
        destructive: true,
      });
      if (!replace) return;
    }
    save.mutate(
      {
        eventId: saveEventId,
        name,
        description: saveDescription.trim() || undefined,
        replaceExisting: existing ? true : undefined,
      },
      {
        onSuccess: () => {
          toast.success('Day template saved');
          setSaveName('');
          setSaveDescription('');
          setSaveEventId(null);
        },
        onError: e => toast.error(errorText(e, 'Could not save the day template.')),
      },
    );
  }

  function submitApply() {
    if (!applyTarget || applyEventId === null) return;
    apply.mutate({ id: applyTarget.id, eventId: applyEventId }, {
      onSuccess: result => {
        toast.success(result.skippedClasses > 0
          ? `Plan started. ${result.skippedClasses} racing class(es) of the template are not entered in this event and were left out.`
          : 'Plan started from the template');
        setApplyTarget(null);
        setApplyEventId(null);
      },
      onError: e => toast.error(errorText(e, 'Could not start the plan from the template.')),
    });
  }

  function submitRename() {
    if (!renameTarget) return;
    update.mutate(
      { id: renameTarget.id, name: renameName.trim(), description: renameDescription.trim() || undefined },
      {
        onSuccess: () => { toast.success('Day template changed'); setRenameTarget(null); },
        onError: e => toast.error(errorText(e, 'Could not change the day template.')),
      },
    );
  }

  async function handleDelete(t: DayTemplateDto) {
    const confirmed = await confirm({
      title: `Delete ${t.name}?`,
      description: 'Plans already made from this template are not changed. This cannot be undone.',
      confirmLabel: 'Delete',
      destructive: true,
    });
    if (!confirmed) return;
    remove.mutate(t.id, {
      onSuccess: () => toast.success('Day template deleted'),
      onError: e => toast.error(errorText(e, 'Could not delete the day template.')),
    });
  }

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-2xl font-semibold">Day templates</h1>
        <p className="text-muted-foreground">
          A template is a saved day: its spans, class groups and rules. Start a new event's plan from one, then change
          it as that day needs. Editing or deleting a template never changes plans already made from it.
        </p>
      </div>

      {canRunEvent && (
        <Card>
          <CardHeader>
            <CardTitle>Save an event's plan as a template</CardTitle>
            <CardDescription>Classes are saved by racing class, so the template fits any event that enters them.</CardDescription>
          </CardHeader>
          <CardContent className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1">
              <Label htmlFor="save-event">Event</Label>
              <EventSelect id="save-event" events={eventList} value={saveEventId} onChange={setSaveEventId} />
            </div>
            <div className="space-y-1">
              <Label htmlFor="save-name">Template name</Label>
              <Input id="save-name" value={saveName} maxLength={150} onChange={e => setSaveName(e.target.value)} />
            </div>
            <div className="space-y-1 sm:col-span-2">
              <Label htmlFor="save-description">Description (optional)</Label>
              <Input id="save-description" value={saveDescription} maxLength={1000}
                     onChange={e => setSaveDescription(e.target.value)} />
            </div>
            <div className="sm:col-span-2">
              <Button onClick={() => void submitSave()} disabled={save.isPending || saveEventId === null || !saveName.trim()}>
                Save as template
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {templates.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          No day templates yet. Plan a day for an event, then save it here.
        </p>
      ) : (
        <div className="rounded-lg border">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Name</TableHead>
                <TableHead>Contents</TableHead>
                <TableHead className="w-40" />
              </TableRow>
            </TableHeader>
            <TableBody>
              {templates.data.map(t => (
                <TableRow key={t.id}>
                  <TableCell>
                    <div className="font-medium">{t.name}</div>
                    {t.description && <div className="text-sm text-muted-foreground">{t.description}</div>}
                  </TableCell>
                  <TableCell className="text-sm text-muted-foreground">
                    {t.dayCount} {t.dayCount === 1 ? 'day' : 'days'}, {t.spanCount} spans, {t.groupCount} class groups
                  </TableCell>
                  <TableCell>
                    {canRunEvent && (
                      <div className="flex items-center gap-1">
                        <Button variant="ghost" size="icon-sm" aria-label={`Use ${t.name} on an event`}
                                onClick={() => { setApplyTarget(t); setApplyEventId(null); }}>
                          <CalendarCheck className="h-4 w-4" />
                        </Button>
                        <Button variant="ghost" size="icon-sm" aria-label={`Rename ${t.name}`}
                                onClick={() => {
                                  setRenameTarget(t);
                                  setRenameName(t.name);
                                  setRenameDescription(t.description ?? '');
                                }}>
                          <Pencil className="h-4 w-4" />
                        </Button>
                        {isAdmin && (
                          <Button variant="ghost" size="icon-sm" aria-label={`Delete ${t.name}`}
                                  onClick={() => handleDelete(t)}>
                            <Trash2 className="h-4 w-4" />
                          </Button>
                        )}
                      </div>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      <Dialog open={applyTarget !== null} onOpenChange={open => { if (!open) setApplyTarget(null); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Start a plan from {applyTarget?.name}</DialogTitle>
            <DialogDescription>
              This replaces the chosen event's whole day plan with a copy of the template. Classes the event enters are
              put in the template's groups; the rest are left for you to place. The event's day dates are kept.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-1">
            <Label htmlFor="apply-event">Event</Label>
            <EventSelect id="apply-event" events={eventList} value={applyEventId} onChange={setApplyEventId} />
          </div>
          <DialogFooter>
            <Button onClick={submitApply} disabled={apply.isPending || applyEventId === null}>Replace the plan</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={renameTarget !== null} onOpenChange={open => { if (!open) setRenameTarget(null); }}>
        <DialogContent>
          <DialogHeader><DialogTitle>Rename the template</DialogTitle></DialogHeader>
          <div className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="rename-name">Name</Label>
              <Input id="rename-name" value={renameName} maxLength={150} onChange={e => setRenameName(e.target.value)} />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rename-description">Description</Label>
              <Input id="rename-description" value={renameDescription} maxLength={1000}
                     onChange={e => setRenameDescription(e.target.value)} />
            </div>
          </div>
          <DialogFooter>
            <Button onClick={submitRename} disabled={update.isPending || !renameName.trim()}>Save</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
      {confirmDialog}
    </div>
  );
}
