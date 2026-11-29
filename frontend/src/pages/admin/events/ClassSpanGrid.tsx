import { Fragment } from 'react';
import { AlertTriangle } from 'lucide-react';
import type { DayPlanSpanDto } from '@/lib/adminApi';
import { cn } from '@/lib/utils';
import { assignClass, classesNeedingAGroup, groupOfClass } from './dayPlanClasses';
import { SPAN_DEFAULTS } from './dayPlanTimes';

interface Props {
  spans: DayPlanSpanDto[];
  eventClasses: { id: number; name: string }[];
  readOnly: boolean;
  onChangeSpan: (spanIndex: number, span: DayPlanSpanDto) => void;
}

/**
 * The day's classes by its spans: one row per entered class, one column per span that holds groups, and in each cell
 * the group the class races in for that span. A cell the span still needs is flagged "needs a group".
 */
export function ClassSpanGrid({ spans, eventClasses, readOnly, onChangeSpan }: Props) {
  const columns = spans.map((span, index) => ({ span, index })).filter(c => c.span.type !== 'BREAK');
  if (columns.length === 0 || eventClasses.length === 0) return null;
  const classIds = eventClasses.map(c => c.id);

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
              {span.name || SPAN_DEFAULTS[span.type].label}
            </div>
          ))}
          {eventClasses.map(ec => (
            <Fragment key={ec.id}>
              <div className="bg-background p-2">{ec.name}</div>
              {columns.map(({ span, index }) => {
                const current = groupOfClass(span, ec.id);
                const missing = classesNeedingAGroup(span, classIds).includes(ec.id);
                return (
                  <div key={index} className={cn('bg-background p-1', missing && 'bg-warning/15')}>
                    <select
                      aria-label={`${ec.name} in ${span.name || SPAN_DEFAULTS[span.type].label}`}
                      className="w-full rounded-md border bg-background px-2 py-1"
                      disabled={readOnly || span.groups.length === 0}
                      value={current < 0 ? '' : String(current)}
                      onChange={e => onChangeSpan(index, assignClass(span, ec.id, e.target.value === '' ? null : Number(e.target.value)))}
                    >
                      <option value="">{missing ? 'Needs a group' : 'Not in this span'}</option>
                      {span.groups.map((g, gi) => (
                        <option key={gi} value={gi}>{g.name || `Group ${gi + 1}`}</option>
                      ))}
                    </select>
                    {missing && (
                      <div className="flex items-center gap-1 px-1 pt-1 text-xs text-warning">
                        <AlertTriangle className="h-3 w-3" />Needs a group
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
