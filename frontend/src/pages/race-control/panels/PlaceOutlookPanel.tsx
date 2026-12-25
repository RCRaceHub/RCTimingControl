import { Fragment, useState } from 'react';
import { Card } from '@/components/ui/card';
import { QueryError } from '@/components/QueryError';
import { usePlaceOutlook } from '@/hooks/race-control/usePlaceOutlook';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import type { PlaceOutlookDriverDto } from '@/lib/raceControlApi';
import { ordinal } from '@/lib/format';

type Props = { eventClassId: number };

/** What the final column says for a driver: "Locked A", "Heading for A", or the span of finals still possible. */
function finalLabel(d: PlaceOutlookDriverDto): string {
  if (!d.projectedFinal) return '';
  if (d.locked) return `Locked ${d.projectedFinal}`;
  const span = d.bestFinal === d.worstFinal ? '' : ` (${d.bestFinal} to ${d.worstFinal})`;
  return `Heading for ${d.projectedFinal}${span}${d.canBump ? ', can bump' : ''}`;
}

/** One line of the needs table: what finishing in a championship position takes. */
function needLabel(position: number, worstPlace: number): string {
  return worstPlace === 0 ? 'not possible' : worstPlace === 1 ? 'win the event' : `${ordinal(worstPlace)} or better`;
}

/**
 * The Outlook panel (#553, experiment switch "placeOutlook", officials only): where each driver of a class ranked by
 * low points is heading while qualifying runs. The range is the best and worst place the rounds still to run could
 * leave them in; the final and event place assume every driver finishes where they start. When the event counts
 * towards a championship that scores the class, a Champ. column shows the position before the event and where the
 * projection leaves the driver, and clicking a driver shows what they need to hold or better it, with rivals held at
 * their projected places. Shows nothing while the switch is off or the class has nothing to project.
 */
export function PlaceOutlookPanel({ eventClassId }: Props) {
  const on = useExperimentFlag('placeOutlook');
  const outlook = usePlaceOutlook(eventClassId, on);
  const [open, setOpen] = useState<number | null>(null);
  if (!on) return null;
  if (outlook.isError) {
    return <QueryError message="Could not load the place outlook." onRetry={outlook.refetch} variant="inline" />;
  }
  const data = outlook.data;
  if (!data?.available) return null;
  const columns = 4 + (data.hasFinals ? 1 : 0) + (data.championship ? 1 : 0);
  return (
    <Card className="p-3" data-testid="place-outlook">
      <div className="flex flex-wrap items-baseline gap-2">
        <h3 className="font-semibold">Outlook</h3>
        <span className="rounded-full border px-2 text-xs text-muted-foreground">
          if everyone finishes where they qualify
        </span>
        <span className="text-xs text-muted-foreground">Rounds still to run: {data.roundsToRun}</span>
      </div>
      <table className="mt-2 w-full text-sm">
        <thead>
          <tr className="text-left text-muted-foreground">
            <th className="pr-2">Now</th>
            <th className="pr-2">Driver</th>
            <th className="pr-2">Range</th>
            {data.hasFinals && <th className="pr-2">Final</th>}
            <th className="pr-2">Event place</th>
            {data.championship && <th>Champ. ({data.championship})</th>}
          </tr>
        </thead>
        <tbody>
          {data.drivers.map((d) => (
            <Fragment key={d.entryId}>
              <tr
                className={data.championship ? 'border-t hover:bg-muted/50' : 'border-t'}
              >
                <td className="pr-2">{d.rank}</td>
                <td className="pr-2">
                  {data.championship ? (
                    <button
                      type="button"
                      className="text-left underline-offset-2 hover:underline"
                      aria-expanded={open === d.entryId}
                      onClick={() => setOpen(open === d.entryId ? null : d.entryId)}
                    >
                      {d.displayName}
                    </button>
                  ) : (
                    d.displayName
                  )}
                </td>
                <td className="pr-2">{d.bestRank === d.worstRank ? d.rank : `${d.bestRank}-${d.worstRank}`}</td>
                {data.hasFinals && <td className="pr-2">{finalLabel(d)}</td>}
                <td className="pr-2">{d.rank}</td>
                {data.championship && (
                  <td>
                    {d.champProjected == null ? '' : ordinal(d.champProjected)}
                    {d.champNow != null && d.champNow !== d.champProjected && (
                      <span className="text-muted-foreground"> (now {ordinal(d.champNow)})</span>
                    )}
                  </td>
                )}
              </tr>
              {open === d.entryId && (
                <tr data-testid="place-needs">
                  <td colSpan={columns} className="bg-muted/40 p-2">
                    <div className="font-medium">What {d.displayName} needs</div>
                    <ul className="mt-1 list-disc pl-5">
                      {d.needs.map((n) => (
                        <li key={n.position}>
                          To finish {ordinal(n.position)} or better: {needLabel(n.position, n.worstPlace)}
                        </li>
                      ))}
                    </ul>
                    <p className="mt-1 text-xs text-muted-foreground">
                      Event places, with every rival at their projected place. A tie on points is settled by
                      countback.
                    </p>
                  </td>
                </tr>
              )}
            </Fragment>
          ))}
        </tbody>
      </table>
    </Card>
  );
}
