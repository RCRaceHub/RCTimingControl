import { useState } from 'react';

import { cn } from '@/lib/utils';
import type { DayPlanDayDto, DaySpanType } from '@/lib/adminApi';
import { TYPE_COLOURS } from './DayTimeline';
import { SPAN_DEFAULTS, formatMinute, layoutDay } from './dayPlanTimes';
import { spanSummary } from './daySpanSummary';

type View = 'days' | 'classes';

interface Props {
  days: DayPlanDayDto[];
  eventClasses: { id: number; name: string }[];
  /** The day being edited, highlighted in both views. */
  activeDay: number;
  /** Jump to a day, with the span opened when one was clicked. */
  onJump: (dayIndex: number, spanIndex: number | null) => void;
}

const PIXELS_PER_MINUTE = 0.5;
const MIN_BLOCK_PIXELS = 28;

/** What a class does in a span of this type, for the class view's ribbons. */
const STAGE_NAMES: Partial<Record<DaySpanType, string>> = {
  FREE_PRACTICE: 'Practice',
  SEEDED_PRACTICE: 'Practice',
  QUALIFYING: 'Qualifying',
  FINALS: 'Finals',
  ONE_OFF: 'One-off',
};

/**
 * The whole meeting at a glance, shown above the day buttons once the plan has two or more days (#869). One view
 * puts every day side by side as a small timeline to the same scale, the other has a row per class and a column per
 * day saying what the class does on each. Either way a click goes to that day; in the class view it opens the class's finals span, or its first span.
 */
export function MeetingOverview({ days, eventClasses, activeDay, onJump }: Props) {
  const [view, setView] = useState<View>('days');
  const nameOf = (id: number) => eventClasses.find(ec => ec.id === id)?.name ?? `Class ${id}`;
  const layouts = days.map(layoutDay);

  return (
    <section aria-label="Meeting overview" className="space-y-3 rounded-md border bg-card p-3">
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <h2 className="text-sm font-semibold">Meeting overview</h2>
        <div role="group" aria-label="Overview view" className="inline-flex rounded-md border border-input overflow-hidden text-sm">
          {([['days', 'By day'], ['classes', 'By class']] as const).map(([value, label]) => (
            <button key={value} type="button" aria-pressed={view === value} onClick={() => setView(value)}
              className={cn('px-3 py-1', view === value ? 'bg-primary text-primary-foreground' : 'bg-background')}>
              {label}
            </button>
          ))}
        </div>
        <span className="text-xs text-muted-foreground">
          {days.length} days · {days.map((d, i) => `Day ${i + 1} ${formatMinute(d.startMinute)} to ${formatMinute(layouts[i].endMinute)}`).join(' · ')}
        </span>
      </div>

      {view === 'days' ? (
        <div className="overflow-x-auto">
        <div className="grid gap-3" style={{ gridTemplateColumns: `repeat(${days.length}, minmax(9rem, 1fr))` }}>
          {days.map((day, dayIndex) => (
            <div key={dayIndex} className="min-w-0 space-y-1">
              <div className={cn('text-xs font-semibold uppercase tracking-wide', dayIndex === activeDay ? 'text-primary' : 'text-muted-foreground')}>
                Day {dayIndex + 1}
              </div>
              {day.spans.length === 0 && <div className="text-xs text-muted-foreground">No spans yet</div>}
              {day.spans.map((span, spanIndex) => {
                const summary = spanSummary(span, nameOf);
                const label = span.name || SPAN_DEFAULTS[span.type].label;
                return (
                  <button
                    key={spanIndex} type="button"
                    aria-label={`Day ${dayIndex + 1}: ${label}${summary.classes && ` · ${summary.classes}`}`}
                    title={`${label}${summary.classes && ` · ${summary.classes}`}`}
                    aria-current={dayIndex === activeDay ? 'true' : undefined}
                    onClick={() => onJump(dayIndex, spanIndex)}
                    style={{ minHeight: Math.max(MIN_BLOCK_PIXELS, span.windowMinutes * PIXELS_PER_MINUTE) }}
                    className={cn('block w-full min-w-0 rounded border px-2 py-1 text-left text-xs', TYPE_COLOURS[span.type],
                      dayIndex === activeDay && 'ring-1 ring-primary/50')}
                  >
                    <span className="block truncate font-medium">{label}{summary.classes && ` · ${summary.classes}`}</span>
                  </button>
                );
              })}
            </div>
          ))}
        </div>
        </div>
      ) : (
        <div className="overflow-x-auto">
          <div className="grid items-center gap-1 text-xs" style={{ gridTemplateColumns: `minmax(6rem, 9rem) repeat(${days.length}, minmax(8rem, 1fr))` }}>
            <span />
            {days.map((_, dayIndex) => (
              <b key={dayIndex} className={dayIndex === activeDay ? 'text-primary' : undefined}>Day {dayIndex + 1}</b>
            ))}
            {eventClasses.length === 0 && <span className="col-span-full text-muted-foreground">No classes entered yet</span>}
            {eventClasses.map(ec => (
              <ClassRow key={ec.id} name={ec.name} eventClassId={ec.id} days={days} onJump={onJump} />
            ))}
          </div>
        </div>
      )}
    </section>
  );
}

/** One class across the days: the stages it runs on each, each cell a button that jumps to the first such span. */
function ClassRow({ name, eventClassId, days, onJump }: {
  name: string;
  eventClassId: number;
  days: DayPlanDayDto[];
  onJump: (dayIndex: number, spanIndex: number | null) => void;
}) {
  return (
    <>
      <span className="truncate">{name}</span>
      {days.map((day, dayIndex) => {
        const spans = day.spans
          .map((span, spanIndex) => ({ span, spanIndex }))
          .filter(({ span }) => STAGE_NAMES[span.type] && span.groups.some(g => g.eventClassIds.includes(eventClassId)));
        if (spans.length === 0) {
          return <span key={dayIndex} className="rounded border border-dashed px-2 py-0.5 text-muted-foreground">not racing</span>;
        }
        const stages = [...new Set(spans.map(({ span }) => STAGE_NAMES[span.type]))].join(' · ');
        const main = spans.find(({ span }) => span.type === 'FINALS') ?? spans[0];
        return (
          <button key={dayIndex} type="button" aria-label={`${name}, day ${dayIndex + 1}: ${stages}`} title={stages}
            onClick={() => onJump(dayIndex, main.spanIndex)}
            className={cn('truncate rounded border px-2 py-0.5 text-left', TYPE_COLOURS[main.span.type])}>
            {stages}
          </button>
        );
      })}
    </>
  );
}
