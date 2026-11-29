import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { cn } from '@/lib/utils';
import { FormatConfigFields } from '@/pages/admin/formats/FormatConfigFields';
import { defaultTimedConfig } from '@/pages/admin/formats/formatDefaults';
import type { DayPlanGroupDto, DayPlanSpanDto } from '@/lib/adminApi';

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
          onClick={() => option.value !== value && onChange(option.value)}
          className={cn('px-3 py-1.5', option.value === value ? 'bg-primary text-primary-foreground' : 'bg-background')}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}

interface Props {
  span: DayPlanSpanDto;
  /** The span's place in its day, which keeps the ids of its fields apart from every other span's. */
  spanIndex: number;
  spanCount: number;
  eventClasses: { id: number; name: string }[];
  readOnly: boolean;
  onChange: (patch: Partial<DayPlanSpanDto>) => void;
  onMove: (by: number) => void;
  onRemove: () => void;
}

/**
 * Everything one span of the day plan can be set to: its window, how its heats are ordered, what happens when it ends,
 * the practice heat length and start, and its class groups. Shown when a block on the timeline is opened (#873).
 * It edits the plan held by the page and saves nothing itself.
 */
export function SpanEditor({ span, spanIndex, spanCount, eventClasses, readOnly, onChange, onMove, onRemove }: Props) {
  const changeGroup = (groupIndex: number, patch: Partial<DayPlanGroupDto>) =>
    onChange({ groups: span.groups.map((g, i) => (i === groupIndex ? { ...g, ...patch } : g)) });

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-1">
        <Label htmlFor={`window-${spanIndex}`} className="text-xs">Window (min)</Label>
        <Input
          id={`window-${spanIndex}`} type="number" min={0} className="w-20" value={span.windowMinutes}
          disabled={readOnly}
          onChange={e => onChange({ windowMinutes: Math.min(1440, Math.max(0, Math.round(Number(e.target.value) || 0))) })}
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

      {span.type !== 'BREAK' && (
        <>
          <div className="flex flex-wrap gap-6">
            <div className="space-y-1">
              <div className="text-xs uppercase text-muted-foreground">Heat order</div>
              <Segmented label="Heat order" value={span.interlaced} disabled={readOnly}
                options={[{ value: true, label: 'Interlaced' }, { value: false, label: 'One group after the other' }]}
                onChange={interlaced => onChange({ interlaced })} />
            </div>
            <div className="space-y-1">
              <div className="text-xs uppercase text-muted-foreground">When this span ends</div>
              <Segmented label="When this span ends" value={span.autoAdvance} disabled={readOnly}
                options={[{ value: true, label: 'Carry straight on' }, { value: false, label: 'Wait for me' }]}
                onChange={autoAdvance => onChange({ autoAdvance })} />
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
                <div className="space-y-1">
                  <Label htmlFor={`group-rounds-${spanIndex}-${groupIndex}`} className="text-xs">Rounds</Label>
                  <Input id={`group-rounds-${spanIndex}-${groupIndex}`} type="number" min={1} max={10} className="w-20"
                    value={group.rounds} disabled={readOnly}
                    onChange={e => changeGroup(groupIndex, { rounds: Math.min(10, Math.max(1, Number(e.target.value) || 1)) })} />
                </div>
                {!readOnly && (
                  <Button size="sm" variant="ghost" className="ml-auto"
                    onClick={() => onChange({ groups: span.groups.filter((_, i) => i !== groupIndex) })}>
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
                        changeGroup(groupIndex, {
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
                      onChange={rules => changeGroup(groupIndex, { rules })}
                    />
                  </fieldset>
                ) : (
                  <div className="flex items-center gap-3 text-sm">
                    <span className="text-muted-foreground">No rules yet, so its classes keep the format they already have.</span>
                    {!readOnly && (
                      <Button size="sm" variant="outline"
                        onClick={() => changeGroup(groupIndex, { rules: defaultTimedConfig() })}>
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
