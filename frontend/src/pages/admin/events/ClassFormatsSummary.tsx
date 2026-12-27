import { Button } from '@/components/ui/button';
import { formatDifferences, formatSummary } from '@/lib/formatSummary';
import type { RaceFormatConfig } from '@/lib/adminApi';

/** One class as the planner shows it: the format it will run and the template its copy came from, if any. */
export interface PlannerClass {
  id: number;
  name: string;
  format: RaceFormatConfig;
  template: { name: string; config: RaceFormatConfig } | null;
  /** Races exist, so the format can no longer change. */
  locked: boolean;
}

/**
 * "What will run" at the top of the day planner: each class's format in plain words and, where its own copy no longer
 * matches its template, which settings differ. Taking the template's settings is an edit like any other, saved with
 * the plan.
 */
export function ClassFormatsSummary({ classes, legsEveryFinal, readOnly, onUseTemplate }: {
  classes: PlannerClass[];
  legsEveryFinal: boolean;
  readOnly: boolean;
  onUseTemplate: (eventClassId: number, format: RaceFormatConfig) => void;
}) {
  if (classes.length === 0) return null;
  return (
    <section aria-label="What will run" className="space-y-2 rounded-md border p-3">
      <h2 className="text-sm font-medium">What will run</h2>
      {classes.map(c => {
        const differences = c.template ? formatDifferences(c.template.config, c.format) : [];
        return (
          <div key={c.id} className="text-sm">
            <div><span className="font-medium">{c.name}:</span> {formatSummary(c.format, legsEveryFinal)}</div>
            {c.template && differences.length > 0 && (
              <div className="mt-1 rounded-md bg-warning/15 p-2 text-xs">
                <div>This class has its own settings, different from the format {c.template.name}:</div>
                <ul className="list-disc pl-4">
                  {differences.map(d => <li key={d.label}>{d.label}: {d.to} (format has {d.from})</li>)}
                </ul>
                {!readOnly && !c.locked && (
                  <Button size="sm" variant="outline" className="mt-1"
                    onClick={() => onUseTemplate(c.id, c.template!.config)}>
                    Use the settings of {c.template.name}
                  </Button>
                )}
              </div>
            )}
          </div>
        );
      })}
    </section>
  );
}
