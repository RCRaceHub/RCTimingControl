import { useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Plus } from 'lucide-react';
import { toast } from 'sonner';

import PageLoading from '@/components/PageLoading';
import { QueryError } from '@/components/QueryError';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { useAdminEventDetail } from '@/hooks/admin/useAdminEvents';
import { useRacingClasses } from '@/hooks/admin/useAdminEventClasses';
import { useConfirm } from '@/components/ConfirmDialog';
import {
  useDayPlan, useEstimateDayPlan, useGenerateFromPlan, useSaveDayPlan, useSeedFromPractice,
} from '@/hooks/admin/useAdminDayPlan';
import { useExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { useMediaQuery } from '@/hooks/useMediaQuery';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorData } from '@/lib/errors';
import { cn } from '@/lib/utils';
import type { DayPlanDayDto, DayPlanSpanDto, DaySpanType, RaceFormatConfig, SpanEstimateDto } from '@/lib/adminApi';
import { ClassSpanGrid } from './ClassSpanGrid';
import { DayTimeline } from './DayTimeline';
import { MeetingOverview } from './MeetingOverview';
import { spanSummary } from './daySpanSummary';
import { SpanEditor } from './SpanEditor';
import { SPAN_DEFAULTS, formatMinute, layoutDay, moveSpan as moveSpanTo, parseMinute, resizeSpan, spanLabel } from './dayPlanTimes';

const EMPTY_DAY: DayPlanDayDto = { planDate: null, startMinute: 540, spans: [] };

/** A span's place counting every span of every day, which is how the estimate answers. */
function flatIndex(days: DayPlanDayDto[], dayIndex: number, spanIndex: number): number {
  return days.slice(0, dayIndex).reduce((n, d) => n + d.spans.length, 0) + spanIndex;
}

/**
 * The experimental day planner (#873): lay out a meeting as typed spans, then put class groups into each. Opened from
 * an event while the Experimental features switch is on. The plan is edited here and saved in one go.
 */
export default function DayPlannerPage() {
  const eventId = Number(useParams().id);
  const { canRunEvent } = useRoles();
  const experimental = useExperimentalSettings();
  const event = useAdminEventDetail(eventId);
  const racingClasses = useRacingClasses();
  const plan = useDayPlan(eventId);
  const save = useSaveDayPlan(eventId);
  const generate = useGenerateFromPlan(eventId);
  const seedFromPractice = useSeedFromPractice(eventId);
  const estimateMutation = useEstimateDayPlan(eventId);
  // The last estimate of the whole plan, one entry per span in plan order across the days
  const [estimates, setEstimates] = useState<SpanEstimateDto[] | null>(null);
  const autoRan = useRef(false);
  const { confirm, dialog: confirmDialog } = useConfirm();
  // Blank: each class heats to the most cars its own format allows
  const [maxCars, setMaxCars] = useState<number | null>(null);
  // What the official has changed and not saved; null shows the saved plan
  const [edited, setEdited] = useState<DayPlanDayDto[] | null>(null);
  // Class formats changed and not saved, by event class id; null shows the saved ones
  const [editedFormats, setEditedFormats] = useState<Record<number, RaceFormatConfig> | null>(null);
  const [dayIndex, setDayIndex] = useState(0);
  // The span whose editor is open, in the shown day; null when none is
  const [openIndex, setOpenIndex] = useState<number | null>(null);
  // On a wide window the editor sits beside the timeline, on a narrow one inside the block
  const wide = useMediaQuery('(min-width: 1024px)');
  const saved = plan.data && plan.data.days.length > 0 ? plan.data.days : [EMPTY_DAY];
  const days = edited ?? saved;
  const classFormats = { ...(plan.data?.classFormats ?? {}), ...(editedFormats ?? {}) };
  const dirty = edited !== null || editedFormats !== null;

  // Spans on Auto are worked out again once, when the planner opens (#869); the official saves to keep them
  useEffect(() => {
    const data = plan.data;
    if (autoRan.current || !data || !canRunEvent || !data.days.some(d => d.spans.some(s => s.autoLength))) return;
    autoRan.current = true;
    estimateMutation.mutate({ days: data.days, classFormats: {} }, {
      onSuccess: result => {
        let changed = 0;
        // Applied to whatever the official has on screen by now, matching spans by place and type, so an edit made
        // while the answer was on its way is kept
        setEdited(current => {
          const base = current ?? data.days;
          let at = 0;
          const next = base.map((d, di) => ({
            ...d,
            spans: d.spans.map((s, si) => {
              const minutes = result.spans[at++]?.minutes;
              const original = data.days[di]?.spans[si];
              if (!s.autoLength || minutes == null || minutes === s.windowMinutes || original?.type !== s.type) return s;
              changed++;
              return { ...s, windowMinutes: Math.min(1440, Math.max(1, minutes)) };
            }),
          }));
          return changed > 0 ? next : current;
        });
        if (changed > 0) {
          toast.info(`Auto changed the length of ${changed} ${changed === 1 ? 'span' : 'spans'} to fit the entries. Save to keep it.`);
        }
      },
      onError: () => toast.error('Could not work out the lengths of the Auto spans. Open the planner again to retry.'),
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [plan.data, canRunEvent]);

  if (experimental.isLoading || event.isLoading || plan.isLoading) return <PageLoading />;
  if (experimental.isError) {
    return <QueryError variant="page" message="Could not load the experimental settings." onRetry={experimental.refetch} />;
  }
  if (event.isError || !event.data) {
    return <QueryError variant="page" message="Could not load the event." onRetry={event.refetch} />;
  }
  if (plan.isError) return <QueryError variant="page" message="Could not load the day plan." onRetry={plan.refetch} />;
  if (!experimental.data?.dayPlanner) {
    return (
      <Alert>
        <AlertDescription>
          The day planner is an experimental feature and is switched off. An admin can switch it on under
          Experimental features.
        </AlertDescription>
      </Alert>
    );
  }

  const classNames = new Map((racingClasses.data ?? []).map(c => [c.id, c.name]));
  const eventClasses = event.data.classes.map(ec => ({
    id: ec.id,
    name: classNames.get(ec.racingClassId ?? -1) ?? `Class ${ec.id}`,
  }));
  const day = days[Math.min(dayIndex, days.length - 1)] ?? EMPTY_DAY;
  const index = Math.min(dayIndex, days.length - 1);
  const layout = layoutDay(day);
  const readOnly = !canRunEvent;

  // Estimates are by position in the plan, so a change of layout or classes makes them stale
  const change = (next: DayPlanDayDto[], keepEstimates = false) => {
    if (!keepEstimates) setEstimates(null);
    setEdited(next);
  };
  const changeDay = (patch: Partial<DayPlanDayDto>, keepEstimates = false) =>
    change(days.map((d, i) => (i === index ? { ...d, ...patch } : d)), keepEstimates);
  // Setting a span's own length (or its switches) leaves the estimates as they are; groups and classes do not
  const changeSpan = (spanIndex: number, patch: Partial<DayPlanSpanDto>) =>
    changeDay({ spans: day.spans.map((s, i) => (i === spanIndex ? { ...s, ...patch } : s)) },
      !('groups' in patch) && !('type' in patch));
  const moveSpan = (spanIndex: number, by: number) =>
    changeDay({ spans: moveSpanTo(day.spans, spanIndex, spanIndex + by) });
  const addSpan = (type: DaySpanType) =>
    changeDay({
      spans: [...day.spans, {
        type, name: null, windowMinutes: SPAN_DEFAULTS[type].windowMinutes, gapSeconds: 120, interlaced: false, seedsQualifying: true,
        autoAdvance: true, countEarlierDays: false, groups: [],
      }],
    });
  const openSpan = openIndex !== null && openIndex < day.spans.length ? openIndex : null;
  const summaries = day.spans.map(span => spanSummary(
    span, id => eventClasses.find(ec => ec.id === id)?.name ?? `Class ${id}`, id => classFormats[id]));
  const editor = openSpan === null ? null : (
    <SpanEditor
      span={day.spans[openSpan]}
      spanIndex={openSpan}
      spanCount={day.spans.length}
      eventClasses={eventClasses}
      readOnly={readOnly}
      classFormats={classFormats}
      onChangeClassFormat={(id, format) => { setEstimates(null); setEditedFormats(current => ({ ...(current ?? {}), [id]: format })); }}
      estimate={estimates?.[flatIndex(days, index, openSpan)] ?? null}
      estimating={estimateMutation.isPending}
      onEstimate={apply => estimateMutation.mutate({ days, classFormats: editedFormats ?? {} }, {
        onSuccess: result => {
          setEstimates(result.spans);
          const minutes = result.spans[flatIndex(days, index, openSpan)]?.minutes;
          // Ticking Auto (apply) sets the switch and the suggested length together, from one update
          if (apply) {
            changeSpan(openSpan, minutes != null
              ? { autoLength: true, windowMinutes: Math.min(1440, Math.max(1, minutes)) } : { autoLength: true });
          }
        },
        onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not estimate the day.'),
      })}
      onChange={patch => changeSpan(openSpan, patch)}
      onMove={by => { moveSpan(openSpan, by); setOpenIndex(openSpan + by); }}
      onRemove={() => { changeDay({ spans: day.spans.filter((_, i) => i !== openSpan) }); setOpenIndex(null); }}
    />
  );

  const onSave = () =>
    // Only the formats changed here go back, so a save cannot overwrite a format changed elsewhere meanwhile
    save.mutate({ days, classFormats: editedFormats ?? {} }, {
      onSuccess: () => {
        setEdited(null);
        setEditedFormats(null);
        toast.success('Day plan saved');
      },
      onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not save the day plan.'),
    });

  const runGenerate = async (replace: boolean) => {
    const ok = await confirm({
      title: replace ? 'Replace the run order?' : 'Make the heats and finals?',
      description: replace
        ? 'The existing heats and finals are thrown away and made again from the plan. This only works while no race has been called or started.'
        : `${maxCars === null ? 'Heats of up to each class\'s own most cars (its format)' : `Heats of up to ${maxCars} cars`} are made for every class in a practice or qualifying span, and empty finals for the finals spans.`,
      confirmLabel: replace ? 'Replace' : 'Generate',
      destructive: replace,
    });
    if (!ok) return;
    generate.mutate({ maxCarsPerHeat: maxCars, replace }, {
      onSuccess: result => toast.success(`Made ${result.races} races. Race control runs them from the event's run order.`),
      onError: error => toast.error(getApiErrorData(error)?.detail ?? 'Could not make the heats.'),
    });
  };

  const runSeedFromPractice = async () => {
    const ok = await confirm({
      title: 'Seed qualifying from practice?',
      description: "The qualifying heats that have not been called are dealt again, quickest practice drivers spread across the heats, as the event's practice ranking says (fastest lap, or best 2 or 3 laps in a row). Drivers moved by hand in those heats are dealt again too, and cars are renumbered by their new place.",
      confirmLabel: 'Seed qualifying',
    });
    if (!ok) return;
    seedFromPractice.mutate(undefined, {
      onSuccess: result => toast.success(`Qualifying seeded from practice: ${result.drivers} drivers placed${result.withoutTime > 0 ? `, ${result.withoutTime} with no practice time kept their place` : ''}.`),
      onError: error => toast.error(getApiErrorData(error)?.detail ?? 'Could not seed qualifying from practice.'),
    });
  };

  return (
    <div className="space-y-6">
      <div>
        <Button asChild variant="ghost" size="sm" className="-ml-1 mb-2">
          <Link to={`/admin/events/${eventId}`}><ArrowLeft className="h-4 w-4 mr-1" />Back to event</Link>
        </Button>
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="text-2xl font-bold">Day planner</h1>
          <Badge variant="secondary">Experimental</Badge>
        </div>
        <p className="text-muted-foreground">{event.data.name}</p>
      </div>

      {days.length > 1 && (
        <MeetingOverview
          days={days} eventClasses={eventClasses} activeDay={index}
          onJump={(dayIndex, spanIndex) => { setDayIndex(dayIndex); setOpenIndex(spanIndex); }}
        />
      )}

      <div className="flex flex-wrap items-end gap-3">
        {days.map((_, i) => (
          <Button key={i} size="sm" variant={i === index ? 'default' : 'outline'} onClick={() => { setDayIndex(i); setOpenIndex(null); }}>
            Day {i + 1}
          </Button>
        ))}
        {!readOnly && days.length > 1 && (
          <Button size="sm" variant="ghost" onClick={() => { change(days.filter((_, i) => i !== index)); setDayIndex(0); setOpenIndex(null); }}>
            Remove day {index + 1}
          </Button>
        )}
        {!readOnly && (
          <Button size="sm" variant="outline" onClick={() => { change([...days, { ...EMPTY_DAY }]); setDayIndex(days.length); setOpenIndex(null); }}>
            <Plus className="h-4 w-4 mr-1" />Add day
          </Button>
        )}
      </div>

      <Card>
        <CardContent className="flex flex-wrap items-end gap-6 pt-6">
          <div className="space-y-1">
            <Label htmlFor="day-start">Day starts</Label>
            <Input
              id="day-start" className="w-24" defaultValue={formatMinute(day.startMinute)} key={`${index}-${day.startMinute}`}
              disabled={readOnly}
              onBlur={e => {
                const minute = parseMinute(e.target.value);
                if (minute !== null) changeDay({ startMinute: minute });
                else e.target.value = formatMinute(day.startMinute);
              }}
            />
          </div>
          <div>
            <div className="text-sm text-muted-foreground">Estimated end</div>
            <div className="text-xl font-bold">{formatMinute(layout.endMinute)}</div>
          </div>
          <p className="text-xs text-muted-foreground max-w-sm">
            Times are estimates from each span's target window. Real heats stretch or shrink a span.
          </p>
        </CardContent>
      </Card>

      <div className={cn('gap-4', wide && openSpan !== null ? 'grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] items-start' : 'space-y-3')}>
        <div className="space-y-3">
          {day.spans.length === 0 && <p className="text-muted-foreground">No spans yet. Add one below.</p>}
          {day.spans.length > 0 && (
            <DayTimeline
              spans={day.spans}
              summaries={summaries}
              startMinute={day.startMinute}
              readOnly={readOnly}
              openIndex={openSpan}
              onOpen={setOpenIndex}
              onResize={(spanIndex, windowMinutes) => changeDay({
                spans: resizeSpan(day.spans, spanIndex, windowMinutes).map((s, i) => (i === spanIndex ? { ...s, autoLength: false } : s)),
              }, true)}
              onMove={(from, to) => {
                changeDay({ spans: moveSpanTo(day.spans, from, to) });
                setOpenIndex(null);
              }}
              editor={!wide && openSpan !== null ? editor : undefined}
            />
          )}
        </div>
        {wide && openSpan !== null && (
          <Card className="sticky top-4">
            <CardContent className="space-y-3 pt-6">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <b>{spanLabel(day.spans[openSpan])}</b>
                  <span className="ml-2 text-sm text-muted-foreground">
                    {formatMinute(layout.spans[openSpan].start)} to {formatMinute(layout.spans[openSpan].end)}
                  </span>
                </div>
                <Button size="sm" variant="ghost" onClick={() => setOpenIndex(null)}>Close</Button>
              </div>
              {editor}
            </CardContent>
          </Card>
        )}
      </div>

      <ClassSpanGrid
        spans={day.spans}
        planSpans={days.flatMap(d => d.spans)}
        eventClasses={eventClasses}
        readOnly={readOnly}
        classFormats={classFormats}
        onChangeSpan={changeSpan}
      />

      {!readOnly && (
        <div className="flex flex-wrap gap-2">
          {(Object.keys(SPAN_DEFAULTS) as DaySpanType[]).filter(type => type !== 'FREE_PRACTICE').map(type => (
            <Button key={type} size="sm" variant="outline" onClick={() => addSpan(type)}>
              <Plus className="h-4 w-4 mr-1" />{SPAN_DEFAULTS[type].label}
            </Button>
          ))}
        </div>
      )}

      {plan.data && plan.data.problems.length > 0 && (
        <Alert>
          <AlertDescription>
            <b>Still to do:</b> {plan.data.problems.join(' · ')}
          </AlertDescription>
        </Alert>
      )}

      {!readOnly && (
        <Button onClick={onSave} disabled={!dirty || save.isPending}>
          {save.isPending ? 'Saving…' : 'Save day plan'}
        </Button>
      )}

      {!readOnly && (
        <div className="rounded-md border p-3 space-y-2">
          <div className="text-sm font-medium">Make the heats</div>
          <p className="text-xs text-muted-foreground">
            Makes the practice and qualifying heats and the empty finals from the saved plan, using each group's rules.
            Race control then runs them in order. Save the plan first. Once seeded practice has finished, Seed qualifying from practice deals the qualifying heats again by practice result.
          </p>
          <div className="flex flex-wrap items-end gap-3">
            <div className="space-y-1">
              <Label htmlFor="max-cars" className="text-xs">Most cars in a heat</Label>
              <Input id="max-cars" type="number" min={1} max={64} className="w-24" value={maxCars ?? ''}
                placeholder="Per class"
                onChange={e => setMaxCars(e.target.value === '' ? null : Math.min(64, Math.max(1, Number(e.target.value) || 1)))} />
            </div>
            <Button disabled={dirty || generate.isPending} onClick={() => runGenerate(false)}>
              Generate heats and finals
            </Button>
            <Button variant="outline" disabled={dirty || generate.isPending} onClick={() => runGenerate(true)}>
              Replace the run order
            </Button>
            <Button variant="outline" disabled={seedFromPractice.isPending} onClick={runSeedFromPractice}>
              Seed qualifying from practice
            </Button>
          </div>
        </div>
      )}
      {confirmDialog}
    </div>
  );
}
