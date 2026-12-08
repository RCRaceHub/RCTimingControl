import { Fragment } from 'react';
import { AlertTriangle } from 'lucide-react';
import type { DayPlanSpanDto, RaceFormatConfig } from '@/lib/adminApi';
import { cn } from '@/lib/utils';
import { assignClass, classesNeedingAGroup, groupOfClass } from './dayPlanClasses';
import { spanLabel } from './dayPlanTimes';
import { formatBrief } from './daySpanSummary';

interface Props {
  spans: DayPlanSpanDto[];
  /** Every span of every day, so a class that qualifies or runs finals on another day is not flagged here. */
  planSpans?: DayPlanSpanDto[];
  eventClasses: { id: number; name: string }[];
  readOnly: boolean;
  /** The race format each class runs to, by event class id, for the line under a qualifying or finals cell. */
  classFormats?: Record<number, RaceFormatConfig>;
  onChangeSpan: (spanIndex: number, patch: Pick<DayPlanSpanDto, 'groups'>) => void;
}

/**
 * Why a cell is flagged. A class needs one qualifying and one finals span in the whole plan, on any day, so the
 * text says it is missing from every span of that kind, not just this column.
 */
function needsText(type: DayPlanSpanDto['type']): string {
  const kind = type === 'FINALS' ? 'finals' : 'qualifying';
  return `Needs a group (in no ${kind} span on any day)`;
}

/**
 * The day's classes by its spans: one row per entered class, one column per span that holds groups, and in each cell
 * the group the class races in for that span. A cell the span still needs is flagged "needs a group".
 */
export function ClassSpanGrid({ spans, planSpans, eventClasses, readOnly, classFormats, onChangeSpan }: Props) {
  const columns = spans.map((span, index) => ({ span, index })).filter(c => c.span.type !== 'BREAK');
  if (columns.length === 0 || eventClasses.length === 0) return null;
  const classIds = eventClasses.map(c => c.id);
  // A day often has two spans of one type, so each column is named with its place in the day too
  const columnName = (span: DayPlanSpanDto, index: number) =>
    `${spanLabel(span)} (span ${index + 1})`;
  // A heats-only class (Reedy Invitational) has no finals, so a finals span never needs a group for it
  const needing = new Map(columns.map(({ span, index }) => [index, new Set(classesNeedingAGroup(span, classIds, planSpans)
    .filter(id => !(span.type === 'FINALS' && (classFormats?.[id] as { heatsOnly?: boolean } | undefined)?.heatsOnly === true)))]));

  return (
    <div className="space-y-2">
      <div className="text-sm font-medium">Classes by span</div>
      <p className="text-xs text-muted-foreground">
        Choose the group each class races in for every span. Add a group to a span first if it has none.
      </p>
      <div className="overflow-x-auto rounded-md border">
        <div className="grid min-w-max items-center gap-px bg-border text-sm"
          style={{ gridTemplateColumns: `minmax(8rem, auto) repeat(${columns.length}, minmax(9rem, 1fr))` }}>
          <div className="bg-muted p-2 font-medium">Class</div>
          {columns.map(({ span, index }) => (
            <div key={index} className="bg-muted p-2 font-medium">
              {columnName(span, index)}
            </div>
          ))}
          {eventClasses.map(ec => (
            <Fragment key={ec.id}>
              <div className="bg-background p-2">{ec.name}</div>
              {columns.map(({ span, index }) => {
                const current = groupOfClass(span, ec.id);
                const missing = needing.get(index)?.has(ec.id) ?? false;
                const warningId = `needs-group-${ec.id}-${index}`;
                const briefId = `format-${ec.id}-${index}`;
                // A class not in the span has no slice to show
                const brief = current >= 0 ? formatBrief(span.type, classFormats?.[ec.id]) : '';
                return (
                  <div key={index} className={cn('p-1', missing ? 'bg-warning/15' : 'bg-background')}>
                    <select
                      aria-label={`${ec.name} in ${columnName(span, index)}`}
                      aria-invalid={missing || undefined}
                      aria-describedby={missing ? warningId : brief ? briefId : undefined}
                      className="w-full rounded-md border bg-background px-2 py-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                      disabled={readOnly || span.groups.length === 0}
                      value={current < 0 ? '' : String(current)}
                      onChange={e => onChangeSpan(index, { groups: assignClass(span, ec.id, e.target.value === '' ? null : Number(e.target.value)).groups })}
                    >
                      <option value="">{missing ? 'Choose a group' : 'Not in this span'}</option>
                      {span.groups.map((g, gi) => (
                        <option key={gi} value={gi}>{g.name || `Group ${gi + 1}`}</option>
                      ))}
                    </select>
                    {brief && <div id={briefId} className="px-1 pt-1 text-xs text-muted-foreground">{brief}</div>}
                    {missing && (
                      <div id={warningId} className="flex items-center gap-1 px-1 pt-1 text-xs text-warning">
                        <AlertTriangle className="h-3 w-3" aria-hidden="true" />
                        {span.groups.length === 0 ? 'Add a group to this span' : needsText(span.type)}
                      </div>
                    )}
                  </div>
                );
              })}
            </Fragment>
          ))}
        </div>
      </div>
    </div>
  );
}
