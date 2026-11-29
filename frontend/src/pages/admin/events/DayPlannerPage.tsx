import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowDown, ArrowLeft, ArrowUp, Plus, Trash2 } from 'lucide-react';
import { toast } from 'sonner';

import PageLoading from '@/components/PageLoading';
import { QueryError } from '@/components/QueryError';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { useAdminEventDetail } from '@/hooks/admin/useAdminEvents';
import { useRacingClasses } from '@/hooks/admin/useAdminEventClasses';
import { useConfirm } from '@/components/ConfirmDialog';
import { useDayPlan, useGenerateFromPlan, useSaveDayPlan, useSeedFromPractice } from '@/hooks/admin/useAdminDayPlan';
import { useExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { useRoles } from '@/hooks/useRoles';
import { getApiErrorData } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { FormatConfigFields } from '@/pages/admin/formats/FormatConfigFields';
import { defaultTimedConfig } from '@/pages/admin/formats/formatDefaults';
import type { DayPlanDayDto, DayPlanGroupDto, DayPlanSpanDto, DaySpanType } from '@/lib/adminApi';
import { ClassSpanGrid } from './ClassSpanGrid';
import { DayTimeline } from './DayTimeline';
import { SPAN_DEFAULTS, formatMinute, layoutDay, moveSpan as moveSpanTo, parseMinute, resizeSpan } from './dayPlanTimes';

const EMPTY_DAY: DayPlanDayDto = { planDate: null, startMinute: 540, spans: [] };

/** A choice of two or more, with the current one shown, as in the control options wireframe (D1). */
function Segmented<T extends string | boolean>({ value, options, onChange, label, disabled }: {
  value: T;
  options: { value: T; label: string }[];
  onChange: (value: T) => void;
  label: string;
  disabled?: boolean;
}) {
  return (
    <div role="group" aria-label={label} className="inline-flex rounded-md border border-input overflow-hidden text-sm">
      {options.map(option => (
        <button
          key={String(option.value)}
          type="button"
          disabled={disabled}
          aria-pressed={option.value === value}
          onClick={() => onChange(option.value)}
          className={cn('px-3 py-1.5', option.value === value ? 'bg-primary text-primary-foreground' : 'bg-background')}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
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
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [maxCars, setMaxCars] = useState(10);
  // What the official has changed and not saved; null shows the saved plan
  const [edited, setEdited] = useState<DayPlanDayDto[] | null>(null);
  const [dayIndex, setDayIndex] = useState(0);
  const saved = plan.data && plan.data.days.length > 0 ? plan.data.days : [EMPTY_DAY];
  const days = edited ?? saved;
  const dirty = edited !== null;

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

  const change = (next: DayPlanDayDto[]) => setEdited(next);
  const changeDay = (patch: Partial<DayPlanDayDto>) =>
    change(days.map((d, i) => (i === index ? { ...d, ...patch } : d)));
  const changeSpan = (spanIndex: number, patch: Partial<DayPlanSpanDto>) =>
    changeDay({ spans: day.spans.map((s, i) => (i === spanIndex ? { ...s, ...patch } : s)) });
  const moveSpan = (spanIndex: number, by: number) =>
    changeDay({ spans: moveSpanTo(day.spans, spanIndex, spanIndex + by) });
  const addSpan = (type: DaySpanType) =>
    changeDay({
      spans: [...day.spans, {
        type, name: null, windowMinutes: SPAN_DEFAULTS[type].windowMinutes, gapSeconds: 120, interlaced: true,
        autoAdvance: true, countEarlierDays: false, groups: [],
      }],
    });
  const changeGroup = (spanIndex: number, groupIndex: number, patch: Partial<DayPlanGroupDto>) =>
    changeSpan(spanIndex, {
      groups: day.spans[spanIndex].groups.map((g, i) => (i === groupIndex ? { ...g, ...patch } : g)),
    });

  const onSave = () =>
    save.mutate(days, {
      onSuccess: () => {
        setEdited(null);
        toast.success('Day plan saved');
      },
      onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not save the day plan.'),
    });

  const runGenerate = async (replace: boolean) => {
    const ok = await confirm({
      title: replace ? 'Replace the run order?' : 'Make the heats and finals?',
      description: replace
        ? 'The existing heats and finals are thrown away and made again from the plan. This only works while no race has been called or started.'
        : `Heats of up to ${maxCars} cars are made for every class in a practice or qualifying span, and empty finals for the finals spans.`,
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
    <div className="space-y-6 max-w-4xl">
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

      <div className="flex flex-wrap items-end gap-3">
        {days.map((_, i) => (
          <Button key={i} size="sm" variant={i === index ? 'default' : 'outline'} onClick={() => setDayIndex(i)}>
            Day {i + 1}
          </Button>
        ))}
        {!readOnly && days.length > 1 && (
          <Button size="sm" variant="ghost" onClick={() => { change(days.filter((_, i) => i !== index)); setDayIndex(0); }}>
            Remove day {index + 1}
          </Button>
        )}
        {!readOnly && (
          <Button size="sm" variant="outline" onClick={() => { change([...days, { ...EMPTY_DAY }]); setDayIndex(days.length); }}>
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
            startMinute={day.startMinute}
            readOnly={readOnly}
            onResize={(spanIndex, windowMinutes) => changeDay({ spans: resizeSpan(day.spans, spanIndex, windowMinutes) })}
            onMove={(from, to) => changeDay({ spans: moveSpanTo(day.spans, from, to) })}
          />
        )}
        {day.spans.map((span, spanIndex) => (
          <Card key={spanIndex} className={span.type === 'BREAK' ? 'bg-muted' : undefined}>
            <CardContent className="space-y-3 pt-6">
              <div className="flex flex-wrap items-center gap-3">
                <div className="w-28 text-sm">
                  <b>{formatMinute(layout.spans[spanIndex].start)}</b> to {formatMinute(layout.spans[spanIndex].end)}
                </div>
                <b>{span.name || SPAN_DEFAULTS[span.type].label}</b>
                <div className="flex items-center gap-1 ml-auto">
                  <Label htmlFor={`window-${spanIndex}`} className="text-xs">Window (min)</Label>
                  <Input
                    id={`window-${spanIndex}`} type="number" min={0} className="w-20" value={span.windowMinutes}
                    disabled={readOnly}
                    onChange={e => changeSpan(spanIndex, { windowMinutes: Math.min(1440, Math.max(0, Math.round(Number(e.target.value) || 0))) })}
                  />
                  {!readOnly && (
                    <>
                      <Button size="icon" variant="ghost" aria-label="Move up" disabled={spanIndex === 0}
                        onClick={() => moveSpan(spanIndex, -1)}><ArrowUp className="h-4 w-4" /></Button>
                      <Button size="icon" variant="ghost" aria-label="Move down" disabled={spanIndex === day.spans.length - 1}
                        onClick={() => moveSpan(spanIndex, 1)}><ArrowDown className="h-4 w-4" /></Button>
                      <Button size="icon" variant="ghost" aria-label="Remove span"
                        onClick={() => changeDay({ spans: day.spans.filter((_, i) => i !== spanIndex) })}>
                        <Trash2 className="h-4 w-4" />
                      </Button>
                    </>
                  )}
                </div>
              </div>

              {span.type !== 'BREAK' && (
                <>
                  <div className="flex flex-wrap gap-6">
                    <div className="space-y-1">
                      <div className="text-xs uppercase text-muted-foreground">Heat order</div>
                      <Segmented label="Heat order" value={span.interlaced} disabled={readOnly}
                        options={[{ value: true, label: 'Interlaced' }, { value: false, label: 'One group after the other' }]}
                        onChange={interlaced => changeSpan(spanIndex, { interlaced })} />
                    </div>
                    <div className="space-y-1">
                      <div className="text-xs uppercase text-muted-foreground">When this span ends</div>
                      <Segmented label="When this span ends" value={span.autoAdvance} disabled={readOnly}
                        options={[{ value: true, label: 'Carry straight on' }, { value: false, label: 'Wait for me' }]}
                        onChange={autoAdvance => changeSpan(spanIndex, { autoAdvance })} />
                    </div>
                  </div>

                  {span.type === 'SEEDED_PRACTICE' && (
                    <div className="flex flex-wrap items-end gap-6">
                      <div className="space-y-1">
                        <Label htmlFor={`heat-minutes-${spanIndex}`} className="text-xs">Practice heat length (min)</Label>
                        <Input id={`heat-minutes-${spanIndex}`} type="number" min={1} max={240} className="w-24"
                          placeholder="Class rules" value={span.heatMinutes ?? ''} disabled={readOnly}
                          onChange={e => {
                            const n = Math.round(Number(e.target.value));
                            changeSpan(spanIndex, { heatMinutes: e.target.value === '' || !n ? null : Math.min(240, Math.max(1, n)) });
                          }} />
                      </div>
                      <div className="space-y-1">
                        <div className="text-xs uppercase text-muted-foreground">Practice start</div>
                        <Segmented label="Practice start" value={span.startType ?? 'DEFAULT'} disabled={readOnly}
                          options={[{ value: 'DEFAULT', label: 'Class rules' }, { value: 'STAGGER', label: 'Staggered' },
                            { value: 'GRID', label: 'Grid' }, { value: 'ROLLING', label: 'Rolling' }]}
                          onChange={v => changeSpan(spanIndex, { startType: v === 'DEFAULT' ? null : v })} />
                      </div>
                    </div>
                  )}

                  {span.groups.map((group, groupIndex) => (
                    <div key={groupIndex} className="rounded-md border p-3 space-y-2">
                      <div className="flex flex-wrap items-end gap-3">
                        <div className="space-y-1">
                          <Label htmlFor={`group-name-${spanIndex}-${groupIndex}`} className="text-xs">Group name</Label>
                          <Input id={`group-name-${spanIndex}-${groupIndex}`} className="w-40" value={group.name}
                            disabled={readOnly} onChange={e => changeGroup(spanIndex, groupIndex, { name: e.target.value })} />
                        </div>
                        <div className="space-y-1">
                          <Label htmlFor={`group-rounds-${spanIndex}-${groupIndex}`} className="text-xs">Rounds</Label>
                          <Input id={`group-rounds-${spanIndex}-${groupIndex}`} type="number" min={1} max={10} className="w-20"
                            value={group.rounds} disabled={readOnly}
                            onChange={e => changeGroup(spanIndex, groupIndex, { rounds: Math.min(10, Math.max(1, Number(e.target.value) || 1)) })} />
                        </div>
                        {!readOnly && (
                          <Button size="sm" variant="ghost" className="ml-auto"
                            onClick={() => changeSpan(spanIndex, { groups: span.groups.filter((_, i) => i !== groupIndex) })}>
                            Remove group
                          </Button>
                        )}
                      </div>
                      <p className="text-xs text-muted-foreground">
                        Classes in a group share the group's rules. Each races its own heats and has its own result.
                      </p>
                      <div className="flex flex-wrap gap-4">
                        {eventClasses.map(ec => (
                          <label key={ec.id} className="flex items-center gap-2 text-sm">
                            <Checkbox
                              checked={group.eventClassIds.includes(ec.id)} disabled={readOnly}
                              onCheckedChange={checked => {
                                const eventClassIds = checked
                                  ? [...group.eventClassIds, ec.id]
                                  : group.eventClassIds.filter(id => id !== ec.id);
                                // Mixing needs two or more classes, so a group down to one stops being mixed
                                changeGroup(spanIndex, groupIndex, {
                                  eventClassIds,
                                  mixClasses: eventClassIds.length > 1 && group.mixClasses,
                                });
                              }}
                            />
                            {ec.name}
                          </label>
                        ))}
                      </div>
                      <div className="space-y-2 rounded-md bg-muted/40 p-2">
                        <div className="text-xs uppercase text-muted-foreground">Rules for this group</div>
                        {group.rules ? (
                          <fieldset disabled={readOnly} className="min-w-0 border-0 p-0">
                            <FormatConfigFields
                              value={group.rules}
                              onChange={rules => changeGroup(spanIndex, groupIndex, { rules })}
                            />
                          </fieldset>
                        ) : (
                          <div className="flex items-center gap-3 text-sm">
                            <span className="text-muted-foreground">No rules yet, so its classes keep the format they already have.</span>
                            {!readOnly && (
                              <Button size="sm" variant="outline"
                                onClick={() => changeGroup(spanIndex, groupIndex, { rules: defaultTimedConfig() })}>
                                Set the rules
                              </Button>
                            )}
                          </div>
                        )}
                      </div>
                      {group.eventClassIds.length > 1 && (
                        <label className="flex items-center gap-2 text-sm">
                          <Checkbox
                            checked={group.mixClasses} disabled={readOnly}
                            onCheckedChange={checked => changeGroup(spanIndex, groupIndex, { mixClasses: checked === true })}
                          />
                          Race these classes together (mixed heats)
                        </label>
                      )}
                    </div>
                  ))}
                  {!readOnly && (
                    <Button size="sm" variant="outline"
                      onClick={() => changeSpan(spanIndex, {
                        groups: [...span.groups, { name: `Group ${span.groups.length + 1}`, rounds: 1, mixClasses: false, eventClassIds: [], rules: null }],
                      })}>
                      <Plus className="h-4 w-4 mr-1" />Add class group
                    </Button>
                  )}
                </>
              )}
            </CardContent>
          </Card>
        ))}
      </div>

      <ClassSpanGrid
        spans={day.spans}
        planSpans={days.flatMap(d => d.spans)}
        eventClasses={eventClasses}
        readOnly={readOnly}
        onChangeSpan={changeSpan}
      />

      {!readOnly && (
        <div className="flex flex-wrap gap-2">
          {(Object.keys(SPAN_DEFAULTS) as DaySpanType[]).map(type => (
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
              <Input id="max-cars" type="number" min={1} max={64} className="w-24" value={maxCars}
                onChange={e => setMaxCars(Math.min(64, Math.max(1, Number(e.target.value) || 1)))} />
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
