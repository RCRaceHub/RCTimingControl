import { Link } from 'react-router-dom';
import { useResultSnapshot } from '@/hooks/race-control/useResultSnapshot';
import { useEliminations } from '@/hooks/race-control/useEliminations';
import { EliminationButtons } from './EliminationButtons';
import { Badge } from '@/components/ui/badge';
import { Card } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { ListChecks, Printer } from 'lucide-react';
import { fmtMs, resultGapLabel } from '@/lib/format';
import { formatTime } from '@/lib/dates';
import { FinishedFlag } from '@/components/FinishedFlag';
import { DnfBadge } from '@/components/DnfBadge';
import { DnsBadge } from '@/components/DnsBadge';
import { useDidNotStart } from '@/hooks/race-control/useDidNotStart';
import { useRoles } from '@/hooks/useRoles';
import { DidNotStartButton } from './DidNotStartButton';

type Props = {
  raceId: number;
  eventId: number;
  onRestart?: () => void;
  isRestarting?: boolean;
};

export function FinishedPanel({ raceId, eventId, onRestart, isRestarting }: Props) {
  const { data, isLoading, error } = useResultSnapshot(raceId);
  const elim = useEliminations(raceId);
  const { canRunEvent } = useRoles();
  const dns = useDidNotStart(raceId, { enabled: canRunEvent });
  // Marking is for the race director and admins; a referee can look
  const canMark = elim.shikabane && canRunEvent;

  if (isLoading) {
    return (
      <Card className="p-6">
        <div className="space-y-2">
          {[...Array(5)].map((_, i) => (
            <div key={i} className="h-6 bg-muted animate-pulse rounded" />
          ))}
        </div>
      </Card>
    );
  }

  if (error || !data) {
    return (
      <Card className="p-6">
        <p className="text-sm text-muted-foreground">
          {error ? 'Could not load results.' : 'No results available yet.'}
        </p>
      </Card>
    );
  }

  const hasPoints = data.positions.some((r) => r.points != null);
  const hasChampionshipPoints = data.positions.some((r) => r.championshipPoints != null);
  const leaderLaps = Math.max(...data.positions.map((r) => r.lapsCompleted));

  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-lg font-semibold">Results — {data.raceLabel}</h2>
          <p className="text-xs text-muted-foreground">
            Finished {formatTime(data.finishedAt, true)}
          </p>
        </div>
        <div className="flex gap-2">
          {onRestart && (
            <Button variant="outline" size="sm" onClick={onRestart} disabled={isRestarting}>
              {isRestarting ? 'Restarting…' : 'Restart Race'}
            </Button>
          )}
          {canRunEvent && (
            <Button variant="outline" size="sm" asChild>
              <Link to={`/race-control/event/${eventId}/lap-review/${raceId}`}>
                <ListChecks className="h-4 w-4 mr-1.5" />
                Review laps
              </Link>
            </Button>
          )}
          <Button variant="outline" size="sm" asChild>
            <Link to={`/race-control/event/${eventId}/results/${raceId}`} target="_blank">
              <Printer className="h-4 w-4 mr-1.5" />
              Print
            </Link>
          </Button>
        </div>
      </div>

      <Table>
        <TableHeader>
          <TableRow>
            <TableHead className="w-10">Pos</TableHead>
            <TableHead>Driver</TableHead>
            <TableHead>Car</TableHead>
            <TableHead className="text-right">Laps</TableHead>
            <TableHead className="text-right">Total Time</TableHead>
            <TableHead className="text-right">Best Lap</TableHead>
            <TableHead className="text-right">Gap</TableHead>
            {hasPoints && <TableHead className="text-right">Points</TableHead>}
            {hasChampionshipPoints && <TableHead className="text-right">Champ. pts</TableHead>}
            {elim.shikabane && <TableHead className="text-right">Shikabane</TableHead>}
            {canRunEvent && <TableHead className="text-right">Did not start</TableHead>}
          </TableRow>
        </TableHeader>
        <TableBody>
          {data.positions.map((row) => (
            <TableRow key={row.entryId}>
              <TableCell className="font-semibold">{row.position}</TableCell>
              <TableCell>
                {row.driverName}{!row.dns && <FinishedFlag />}
                {elim.deadOrder.has(row.entryId) && (
                  <Badge variant="outline" className="ml-2 text-[10px] px-1 py-0 border-destructive text-destructive">
                    DEAD #{elim.deadOrder.get(row.entryId)}
                  </Badge>
                )}
              </TableCell>
              <TableCell>{row.carNumber ?? '—'}</TableCell>
              <TableCell className="text-right font-mono">{row.lapsCompleted}<DnfBadge dnf={row.dnf} /><DnsBadge dns={row.dns} /></TableCell>
              <TableCell className="text-right font-mono">{fmtMs(row.totalTimeMs)}</TableCell>
              <TableCell className="text-right font-mono">{fmtMs(row.bestLapMs)}</TableCell>
              <TableCell className="text-right font-mono text-muted-foreground">
                {resultGapLabel(row, leaderLaps)}
              </TableCell>
              {hasPoints && <TableCell className="text-right font-mono">{row.points ?? '—'}</TableCell>}
              {hasChampionshipPoints && (
                <TableCell className="text-right font-mono">{row.championshipPoints ?? '—'}</TableCell>
              )}
              {elim.shikabane && (
                <TableCell className="text-right">
                  {canMark && <EliminationButtons entryId={row.entryId} elim={elim} />}
                </TableCell>
              )}
              {canRunEvent && (
                <TableCell className="text-right">
                  {(row.lapsCompleted === 0 || row.dns || dns.marked.has(row.entryId)) && (
                    <DidNotStartButton entryId={row.entryId} dns={dns} resultSaysDns={row.dns} />
                  )}
                </TableCell>
              )}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
  );
}
