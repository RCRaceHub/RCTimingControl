import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { cn } from '@/lib/utils';
import type { DayPlanGroupDto, DayPlanSpanDto, RaceFormatConfig, SpanEstimateDto } from '@/lib/adminApi';
import { formatGap, longestFormatGap } from './dayPlanClasses';
import { ClassFormatSlices } from './ClassFormatSlices';
import { PRACTICE_KINDS, practiceKind, type PracticeKind } from './dayPlanTimes';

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

/** What changing a practice span to a kind sets: free has no heats, so no heat length or start; timed and seeded do. */
function practicePatch(kind: PracticeKind): Partial<DayPlanSpanDto> {
  return kind === 'FREE'
    ? { type: 'FREE_PRACTICE', seedsQualifying: true, heatMinutes: null, startType: null }
    : { type: 'SEEDED_PRACTICE', seedsQualifying: kind === 'SEEDED' };
}

interface Props {
  span: DayPlanSpanDto;
  /** The span's place in its day, which keeps the ids of its fields apart from every other span's. */
  spanIndex: number;
  spanCount: number;
  eventClasses: { id: number; name: string }[];
  readOnly: boolean;
  /** The race format each event class runs to, by event class id. */
  classFormats: Record<number, RaceFormatConfig>;
  onChangeClassFormat: (eventClassId: number, format: RaceFormatConfig) => void;
  /** The last estimate asked for this span, or null before one has been. */
  estimate: SpanEstimateDto | null;
  estimating: boolean;
  /** Asks for an estimate of the whole plan; with `apply` the suggested length is also put in this span's window. */
  onEstimate: (apply: boolean) => void;
  onChange: (patch: Partial<DayPlanSpanDto>) => void;
  onMove: (by: number) => void;
  onRemove: () => void;
}

/**
 * True when a span's rounds come from the classes' formats, so the group has no Rounds box of its own. A finals span
 * always does: its finals, and any rounds of them, come from each class's format. A qualifying span does when the
 * ticked classes' formats give Qualifying Heats: classes racing apart need every format to give heats, classes racing
 * together take the most any of them asks for, so one is enough. Otherwise (practice, a one-off race, no classes yet,
 * or Timed and Shikabane formats) the group's Rounds is still used.
 */
function roundsFromFormats(type: string, group: DayPlanGroupDto, formats: Record<number, RaceFormatConfig>): boolean {
  if (type === 'FINALS') return true;
  if (type !== 'QUALIFYING' || group.eventClassIds.length === 0) return false;
  const hasHeats = (id: number) => 'qualifyingHeats' in (formats[id] ?? {}) && (formats[id] as { qualifyingHeats: number }).qualifyingHeats >= 1;
  return group.mixClasses ? group.eventClassIds.some(hasHeats) : group.eventClassIds.every(hasHeats);
}

/**
 * Everything one span of the day plan can be set to: its window, how its heats are ordered, what happens when it ends,
 * the practice heat length and start, and its class groups. Shown when a block on the timeline is opened (#873).
 * It edits the plan held by the page and saves nothing itself.
 */
export function SpanEditor({ span, spanIndex, spanCount, eventClasses, readOnly, classFormats, onChangeClassFormat, estimate, estimating, onEstimate, onChange, onMove, onRemove }: Props) {
  const changeGroup = (groupIndex: number, patch: Partial<DayPlanGroupDto>) =>
    onChange({ groups: span.groups.map((g, i) => (i === groupIndex ? { ...g, ...patch } : g)) });

  // A format whose gap changed (or whose type was switched) sets the span's gap from the span's classes
  const changeClassFormat = (eventClassId: number, format: RaceFormatConfig) => {
    onChangeClassFormat(eventClassId, format);
    const before = classFormats[eventClassId];
    if (before && before.type === format.type && formatGap(before, span.type) === formatGap(format, span.type)) return;
    const gap = longestFormatGap(span.groups.flatMap(g => g.eventClassIds), { ...classFormats, [eventClassId]: format },
      span.type);
    if (gap != null) onChange({ gapSeconds: gap });
  };

  const kind = practiceKind(span);

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-1">
        <Label htmlFor={`window-${spanIndex}`} className="text-xs">Window (min)</Label>
        <Input
          id={`window-${spanIndex}`} type="number" min={0} className="w-20" value={span.windowMinutes}
          disabled={readOnly}
          // A length typed by hand takes the span off Auto, which would otherwise work it out again on opening
          onChange={e => onChange({ windowMinutes: Math.min(1440, Math.max(0, Math.round(Number(e.target.value) || 0))), autoLength: false })}
        />
        {!readOnly && (
          <>
            <Button size="icon" variant="ghost" aria-label="Move up" disabled={spanIndex === 0}
              onClick={() => onMove(-1)}><ArrowUp className="h-4 w-4" /></Button>
            <Button size="icon" variant="ghost" aria-label="Move down" disabled={spanIndex === spanCount - 1}
              onClick={() => onMove(1)}><ArrowDown className="h-4 w-4" /></Button>
            <Button size="icon" variant="ghost" aria-label="Remove span" onClick={onRemove}>
              <Trash2 className="h-4 w-4" />
            </Button>
          </>
        )}
      </div>

      {span.type !== 'FREE_PRACTICE' && span.type !== 'BREAK' && (
        <div className="space-y-2 rounded-md border bg-background p-3" data-testid="span-estimate">
          <div className="flex flex-wrap items-center gap-3">
            <Button size="sm" variant="outline" disabled={estimating} onClick={() => onEstimate(false)}>Estimate</Button>
            <div className="flex items-center gap-2">
              <Checkbox id={`auto-length-${spanIndex}`} checked={span.autoLength === true} disabled={readOnly}
                onCheckedChange={checked => (checked === true ? onEstimate(true) : onChange({ autoLength: false }))} />
              <Label htmlFor={`auto-length-${spanIndex}`} className="text-xs">
                Auto: keep the length up to date from the entries
              </Label>
            </div>
          </div>
          {estimate && estimate.minutes === null && (
            <p className="text-xs text-muted-foreground">Nothing to estimate yet: none of this span's classes has entries.</p>
          )}
          {estimate && estimate.minutes !== null && (
            <div className="space-y-1 text-sm">
              <div className="font-medium text-success">
                Suggested: {estimate.minutes} min
                <span className="font-normal text-muted-foreground"> (now {span.windowMinutes})</span>
              </div>
              <ul className="space-y-0.5 text-xs text-muted-foreground">
                {estimate.lines.map((line, i) => (
                  <li key={i}>
                    {line.eventClassIds.map(id => eventClasses.find(c => c.id === id)?.name ?? `Class ${id}`).join(' + ')}: {line.working}
                  </li>
                ))}
                {estimate.gapMinutes > 0 && <li>Gaps between races: {estimate.gapMinutes} min</li>}
              </ul>
              {!readOnly && estimate.minutes !== span.windowMinutes && (
                <Button size="sm"
                  onClick={() => onChange({ windowMinutes: Math.min(1440, Math.max(1, estimate.minutes ?? 1)) })}>
                  Apply {estimate.minutes} min
                </Button>
              )}
              {!readOnly && estimate.minutes === span.windowMinutes && (
                // A greyed-out Apply looked like a broken control once Auto had set the window to the suggestion
                <p className="text-xs text-muted-foreground" data-testid="span-estimate-matches">
                  The window already matches this estimate. Change the window or press Estimate again to get a new one.
                </p>
              )}
            </div>
          )}
        </div>
      )}

      {kind !== null && (
        <div className="space-y-1">
          <div className="text-xs uppercase text-muted-foreground">Practice type</div>
          <Segmented label="Practice type" value={kind} disabled={readOnly}
            options={PRACTICE_KINDS}
            onChange={kind => onChange(practicePatch(kind))} />
          <p className="text-xs text-muted-foreground">
            {kind === 'FREE' && 'Open track to run and set up the car: no heats are made and nothing is scored.'}
            {kind === 'TIMED' && 'Heats with the drivers in them. The results are kept but do not seed qualifying.'}
            {kind === 'SEEDED' && 'Heats whose results seed the qualifying heats.'}
          </p>
        </div>
      )}

      {span.type !== 'BREAK' && (
        <>
          <div className="flex flex-wrap gap-6">
            <div className="space-y-1">
              <div className="text-xs uppercase text-muted-foreground">When this span ends</div>
              <Segmented label="When this span ends" value={span.autoAdvance} disabled={readOnly}
                options={[{ value: true, label: 'Carry straight on' }, { value: false, label: 'Wait for me' }]}
                onChange={autoAdvance => onChange({ autoAdvance })} />
            </div>
            {span.type !== 'FREE_PRACTICE' && (
              <div className="space-y-1">
                <Label htmlFor={`gap-minutes-${spanIndex}`} className="text-xs">Gap between races (min)</Label>
                <Input id={`gap-minutes-${spanIndex}`} type="number" min={0} max={60} step={0.5} className="w-24"
                  value={span.gapSeconds / 60} disabled={readOnly}
                  onChange={e => {
                    const minutes = Number(e.target.value);
                    if (e.target.value === '' || !Number.isFinite(minutes)) return;
                    onChange({ gapSeconds: Math.round(Math.min(60, Math.max(0, minutes)) * 60) });
                  }} />
                <p className="max-w-xs text-xs text-muted-foreground">
                  The pause between one race finishing and the next starting. Auto run waits this long, and the
                  estimates allow for it.
                </p>
              </div>
            )}
          </div>

          {span.type === 'SEEDED_PRACTICE' && (
            <div className="flex flex-wrap items-end gap-6">
              <div className="space-y-1">
                <Label htmlFor={`heat-minutes-${spanIndex}`} className="text-xs">Practice heat length (min)</Label>
                <Input id={`heat-minutes-${spanIndex}`} type="number" min={1} max={240} className="w-24"
                  placeholder="Class rules" value={span.heatMinutes ?? ''} disabled={readOnly}
                  onChange={e => {
                    const n = Math.round(Number(e.target.value));
                    onChange({ heatMinutes: e.target.value === '' || !n ? null : Math.min(240, Math.max(1, n)) });
                  }} />
              </div>
              <div className="space-y-1">
                <div className="text-xs uppercase text-muted-foreground">Practice start</div>
                <Segmented label="Practice start" value={span.startType ?? 'DEFAULT'} disabled={readOnly}
                  options={[{ value: 'DEFAULT', label: 'Class rules' }, { value: 'STAGGER', label: 'Staggered' },
                    { value: 'GRID', label: 'Grid' }, { value: 'ROLLING', label: 'Rolling' }]}
                  onChange={v => onChange({ startType: v === 'DEFAULT' ? null : v })} />
              </div>
            </div>
          )}

          {span.groups.map((group, groupIndex) => (
            <div key={groupIndex} className="rounded-md border bg-background p-3 space-y-2">
              <div className="flex flex-wrap items-end gap-3">
                <div className="space-y-1">
                  <Label htmlFor={`group-name-${spanIndex}-${groupIndex}`} className="text-xs">Group name</Label>
                  <Input id={`group-name-${spanIndex}-${groupIndex}`} className="w-40" value={group.name}
                    disabled={readOnly} onChange={e => changeGroup(groupIndex, { name: e.target.value })} />
                </div>
                {!roundsFromFormats(span.type, group, classFormats) && (
                  <div className="space-y-1">
                    <Label htmlFor={`group-rounds-${spanIndex}-${groupIndex}`} className="text-xs">Rounds</Label>
                    <Input id={`group-rounds-${spanIndex}-${groupIndex}`} type="number" min={1} max={10} className="w-20"
                      value={group.rounds} disabled={readOnly}
                      onChange={e => changeGroup(groupIndex, { rounds: Math.min(10, Math.max(1, Number(e.target.value) || 1)) })} />
                  </div>
                )}
                {!readOnly && (
                  <Button size="sm" variant="ghost" className="ml-auto"
                    onClick={() => onChange({ groups: span.groups.filter((_, i) => i !== groupIndex) })}>
                    Remove group
                  </Button>
                )}
              </div>
              <p className="text-xs text-muted-foreground">
                Each class races its own heats and has its own result. The rules shown are the class's own race format.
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
                        const groups = span.groups.map((g, i) => (i === groupIndex
                          ? { ...g, eventClassIds, mixClasses: eventClassIds.length > 1 && g.mixClasses } : g));
                        // A class joining the span brings its format's gap between races
                        const gap = checked ? longestFormatGap(groups.flatMap(g => g.eventClassIds), classFormats, span.type) : null;
                        onChange(gap == null ? { groups } : { groups, gapSeconds: gap });
                      }}
                    />
                    {ec.name}
                  </label>
                ))}
              </div>
              {(span.type === 'QUALIFYING' || span.type === 'FINALS') && (
                <ClassFormatSlices
                  slice={span.type === 'QUALIFYING' ? 'qualifying' : 'finals'}
                  classes={group.eventClassIds.map(id => ({ id, name: eventClasses.find(ec => ec.id === id)?.name ?? `Class ${id}` }))}
                  formats={classFormats}
                  readOnly={readOnly}
                  onChange={changeClassFormat}
                />
              )}
              {group.eventClassIds.length > 1 && (
                <label className="flex items-center gap-2 text-sm">
                  <Checkbox
                    checked={group.mixClasses} disabled={readOnly}
                    onCheckedChange={checked => changeGroup(groupIndex, { mixClasses: checked === true })}
                  />
                  Race these classes together (mixed heats)
                </label>
              )}
            </div>
          ))}
          {!readOnly && (
            <Button size="sm" variant="outline"
              onClick={() => onChange({
                groups: [...span.groups, { name: `Group ${span.groups.length + 1}`, rounds: 1, mixClasses: false, eventClassIds: [], rules: null }],
              })}>
              <Plus className="h-4 w-4 mr-1" />Add class group
            </Button>
          )}
        </>
      )}
    </div>
  );
}
