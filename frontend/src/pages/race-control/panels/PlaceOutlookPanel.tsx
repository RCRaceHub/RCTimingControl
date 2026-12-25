import { Card } from '@/components/ui/card';
import { QueryError } from '@/components/QueryError';
import { usePlaceOutlook } from '@/hooks/race-control/usePlaceOutlook';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import type { PlaceOutlookDriverDto } from '@/lib/raceControlApi';

type Props = { eventClassId: number };

/** What the final column says for a driver: "Locked A", "Heading for A", or the span of finals still possible. */
function finalLabel(d: PlaceOutlookDriverDto): string {
  if (!d.projectedFinal) return '';
  if (d.locked) return `Locked ${d.projectedFinal}`;
  const span = d.bestFinal === d.worstFinal ? '' : ` (${d.bestFinal} to ${d.worstFinal})`;
  return `Heading for ${d.projectedFinal}${span}${d.canBump ? ', can bump' : ''}`;
}

/**
 * The Outlook panel (#553, experiment switch "placeOutlook", officials only): where each driver of a class ranked by
 * low points is heading while qualifying runs. The range is the best and worst place the rounds still to run could
 * leave them in; the final and event place assume every driver finishes where they start. Shows nothing while the
 * switch is off or the class has nothing to project.
 */
export function PlaceOutlookPanel({ eventClassId }: Props) {
  const on = useExperimentFlag('placeOutlook');
  const outlook = usePlaceOutlook(eventClassId, on);
  if (!on) return null;
  if (outlook.isError) {
    return <QueryError message="Could not load the place outlook." onRetry={outlook.refetch} variant="inline" />;
  }
  const data = outlook.data;
  if (!data?.available) return null;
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
            <th>Event place</th>
          </tr>
        </thead>
        <tbody>
          {data.drivers.map((d) => (
            <tr key={d.entryId} className="border-t">
              <td className="pr-2">{d.rank}</td>
              <td className="pr-2">{d.displayName}</td>
              <td className="pr-2">{d.bestRank === d.worstRank ? d.rank : `${d.bestRank}-${d.worstRank}`}</td>
              {data.hasFinals && <td className="pr-2">{finalLabel(d)}</td>}
              <td>{d.rank}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </Card>
  );
}
