import { useEffect, useRef, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Plus } from 'lucide-react';
import { toast } from 'sonner';

import PageLoading from '@/components/PageLoading';
import { QueryError } from '@/components/QueryError';
import { Alert, AlertDescription } from '@/components/ui/alert';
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
import { useFinalLegsScope } from '@/hooks/race-control/useFinalLegsScope';
import { formatDifferences } from '@/lib/formatSummary';
import { useDayPlanDefaults } from '@/hooks/admin/useAdminDefaults';
import { useMediaQuery } from '@/hooks/useMediaQuery';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorData } from '@/lib/errors';
import type { DayPlanDayDto, DayPlanSpanDto, DaySpanType, HeatLineupDto, RaceFormatConfig, SpanEstimateDto } from '@/lib/adminApi';
import { ClassFormatsSummary, type PlannerClass } from './ClassFormatsSummary';
import { ClassSpanGrid } from './ClassSpanGrid';
import { DayTimeline } from './DayTimeline';
import { GenerateReviewDialog } from './GenerateReviewDialog';
import { MeetingOverview } from './MeetingOverview';
import { classesNeedingAGroup, formatGap, longestFormatGap } from './dayPlanClasses';
import { spanSummary } from './daySpanSummary';
import { SpanEditor } from './SpanEditor';
import { SPAN_LABELS, formatMinute, layoutDay, moveSpan as moveSpanTo, parseMinute, resizeSpan } from './dayPlanTimes';

const EMPTY_DAY: DayPlanDayDto = { planDate: null, startMinute: 540, spans: [] };

/** A span's place counting every span of every day, which is how the estimate answers. */
function flatIndex(days: DayPlanDayDto[], dayIndex: number, spanIndex: number): number {
  return days.slice(0, dayIndex).reduce((n, d) => n + d.spans.length, 0) + spanIndex;
}

/**
 * The day planner (#873): lay out a meeting as typed spans, then put class groups into each. Opened from an event with
 * Plan the day. The plan is edited here and saved in one go.
 */
export default function DayPlannerPage() {
  const eventId = Number(useParams().id);
  const { canRunEvent } = useRoles();
  const event = useAdminEventDetail(eventId);
  const racingClasses = useRacingClasses();
  const plan = useDayPlan(eventId);
  const save = useSaveDayPlan(eventId);
  const generate = useGenerateFromPlan(eventId);
  const seedFromPractice = useSeedFromPractice(eventId);
  const estimateMutation = useEstimateDayPlan(eventId);
  // What a new span starts with comes from the server, so adding one waits until it has loaded
  const planDefaults = useDayPlanDefaults();
  // The last estimate of the whole plan, one entry per span in plan order across the days
  const [estimates, setEstimates] = useState<SpanEstimateDto[] | null>(null);
  const autoRan = useRef(false);
  const { confirm, dialog: confirmDialog } = useConfirm();
  // Blank: each class heats to the most cars its own format allows
  const [maxCars, setMaxCars] = useState<number | null>(null);
  const [reviewOpen, setReviewOpen] = useState(false);
  // Race control's Generate and Regenerate land here with ?review=1 and the review open once the plan has loaded (#1030)
  const [searchParams, setSearchParams] = useSearchParams();
  const wantsReview = searchParams.get('review') === '1';
  const reviewShown = reviewOpen || (wantsReview && !!plan.data);
  const setReview = (open: boolean) => {
    setReviewOpen(open);
    if (!open && wantsReview) setSearchParams({}, { replace: true });
  };
  const legsEveryFinal = useFinalLegsScope(eventId).data === 'ALL';
  // What the official has changed and not saved; null shows the saved plan
  const [edited, setEdited] = useState<DayPlanDayDto[] | null>(null);
  // Class formats changed and not saved, by event class id; null shows the saved ones
  const [editedFormats, setEditedFormats] = useState<Record<number, RaceFormatConfig> | null>(null);
  const [dayIndex, setDayIndex] = useState(0);
  // The span whose editor is open, in the shown day; null when none is
  const [openIndex, setOpenIndex] = useState<number | null>(null);
  // The open span grows in place; on a narrow window the other spans fold to one line meanwhile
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

  if (event.isLoading || plan.isLoading) return <PageLoading />;
  if (event.isError || !event.data) {
    return <QueryError variant="page" message="Could not load the event." onRetry={event.refetch} />;
  }
  if (plan.isError) return <QueryError variant="page" message="Could not load the day plan." onRetry={plan.refetch} />;
  const classNames = new Map((racingClasses.data ?? []).map(c => [c.id, c.name]));
  const eventClasses = event.data.classes.map(ec => ({
    id: ec.id,
    name: classNames.get(ec.racingClassId ?? -1) ?? `Class ${ec.id}`,
  }));
  const plannerClasses: PlannerClass[] = event.data.classes.flatMap(ec => {
    const format = classFormats[ec.id];
    if (!format) return [];
    return [{
      id: ec.id,
      name: eventClasses.find(c => c.id === ec.id)!.name,
      format,
      template: ec.templateName && ec.templateConfig ? { name: ec.templateName, config: ec.templateConfig } : null,
      locked: ec.hasRaces === true,
    }];
  });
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
  const addSpan = (type: DaySpanType) => {
    const spanDefaults = planDefaults.data;
    if (!spanDefaults) return;
    // A new span starts with one group holding the event's classes. A qualifying or
    // finals span takes only the classes no span of that type holds yet, since a class has one continuous set of
    // each; a second span can still carry it over to the next day.
    const base: DayPlanSpanDto = {
      type, name: null, windowMinutes: spanDefaults.spans.find(s => s.type === type)!.windowMinutes,
      gapSeconds: spanDefaults.gapSeconds, interlaced: false, seedsQualifying: true,
      autoAdvance: true, countEarlierDays: false, groups: [],
    };
    const everyClass = eventClasses.map(ec => ec.id);
    const needing = type === 'QUALIFYING' || type === 'FINALS'
      ? classesNeedingAGroup(base, everyClass, [...days.flatMap(d => d.spans), base], classFormats)
      : everyClass;
    const prefilled = type !== 'BREAK' && needing.length > 0;
    changeDay({
      spans: [...day.spans, prefilled ? {
        ...base,
        gapSeconds: longestFormatGap(needing, classFormats, type) ?? base.gapSeconds,
        groups: [{ name: 'Group 1', rounds: 1, mixClasses: false, eventClassIds: needing, rules: null }],
      } : base],
    });
  };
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

  // Taking a template's settings also takes its gap between races into the spans that hold the class
  const takeTemplate = (id: number, format: RaceFormatConfig) => {
    const formats = { ...classFormats, [id]: format };
    setEstimates(null);
    setEditedFormats(current => ({ ...(current ?? {}), [id]: format }));
    const withGap = (span: DayPlanSpanDto) => {
      const ids = span.groups.flatMap(g => g.eventClassIds);
      if (!ids.includes(id) || formatGap(classFormats[id], span.type) === formatGap(format, span.type)) return span;
      return { ...span, gapSeconds: longestFormatGap(ids, formats, span.type) ?? span.gapSeconds };
    };
    const next = days.map(d => ({ ...d, spans: d.spans.map(withGap) }));
    if (next.some((d, i) => d.spans.some((s, j) => s !== days[i].spans[j]))) setEdited(next);
  };

  const onSave = async () => {
    // A save that changes how a class runs says so first, since it replaces the class's own settings
    const changes = Object.entries(editedFormats ?? {}).flatMap(([id, format]) => {
      const before = plan.data?.classFormats?.[Number(id)];
      const differences = before ? formatDifferences(before, format) : [];
      const name = eventClasses.find(c => c.id === Number(id))?.name ?? `Class ${id}`;
      return differences.map(d => `${name}: ${d.label} ${d.from} → ${d.to}`);
    });
    if (changes.length > 0 && !(await confirm({
      title: 'Change how these classes run?',
      description: changes.join('\n'),
      confirmLabel: 'Save changes',
    }))) return;
    // Only the formats changed here go back, so a save cannot overwrite a format changed elsewhere meanwhile
    save.mutate({ days, classFormats: editedFormats ?? {} }, {
      onSuccess: () => {
        setEdited(null);
        setEditedFormats(null);
        toast.success('Day plan saved');
      },
      onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not save the day plan.'),
    });
  };

  const runGenerate = (replace: boolean, heatLineups: HeatLineupDto[]) => {
    generate.mutate({ maxCarsPerHeat: maxCars, replace, heatLineups }, {
      onSuccess: result => {
        setReview(false);
        toast.success(`Made ${result.races} races. Race control runs them from the event's run order.`);
      },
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
        <h1 className="text-2xl font-bold">Day planner</h1>
        <p className="text-muted-foreground">{event.data.name}</p>
      </div>

      <ClassFormatsSummary classes={plannerClasses} readOnly={readOnly}
        legsEveryFinal={legsEveryFinal} onUseTemplate={takeTemplate} />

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
            editor={openSpan !== null ? editor : undefined}
            foldOthers={!wide}
          />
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
          {(Object.keys(SPAN_LABELS) as DaySpanType[]).filter(type => type !== 'FREE_PRACTICE').map(type => (
            <Button key={type} size="sm" variant="outline" disabled={!planDefaults.data} onClick={() => addSpan(type)}>
              <Plus className="h-4 w-4 mr-1" />{SPAN_LABELS[type]}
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
            <Button disabled={dirty || generate.isPending} onClick={() => setReviewOpen(true)}>
              Review and generate
            </Button>
            <Button variant="outline" disabled={seedFromPractice.isPending} onClick={runSeedFromPractice}>
              Seed qualifying from practice
            </Button>
          </div>
        </div>
      )}
      <GenerateReviewDialog
        eventId={eventId} open={reviewShown} onOpenChange={setReview} days={plan.data?.days ?? []}
        eventClasses={eventClasses} maxCars={maxCars} onConfirm={runGenerate} pending={generate.isPending}
        classFormats={plan.data?.classFormats ?? {}} legsEveryFinal={legsEveryFinal} />
      {confirmDialog}
    </div>
  );
}
