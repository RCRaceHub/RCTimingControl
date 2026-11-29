import type { FinalsRounds } from '@/lib/boardsApi';
import { cn } from '@/lib/utils';

const CELL = 'px-3 py-1.5';

/**
 * The combined result of finals run in rounds: each driver's points in every scored round (a dropped round is struck
 * through) and the total, lowest first. Used on the finals results tab and the officials' printout.
 */
export function FinalsRoundsTable({ rounds }: { rounds: FinalsRounds }) {
  return (
    <table className="w-full text-sm" aria-label={`${rounds.className} finals overall`}>
      <thead>
        <tr className="border-b text-left text-muted-foreground">
          <th scope="col" className={CELL}>Pos</th>
          <th scope="col" className={CELL}>Car</th>
          <th scope="col" className={CELL}>Driver</th>
          {rounds.scoredRounds.map((n) => (
            <th key={n} scope="col" className={cn(CELL, 'text-right')}>Round {n}</th>
          ))}
          <th scope="col" className={cn(CELL, 'text-right')}>Points</th>
        </tr>
      </thead>
      <tbody>
        {rounds.rows.map((row) => (
          <tr key={row.entryId} className="border-b last:border-0 print:break-inside-avoid">
            <td className={cn(CELL, 'font-semibold tabular-nums')}>{row.position}</td>
            <td className={cn(CELL, 'tabular-nums')}>{row.carNumber ?? '—'}</td>
            <td className={CELL}>{row.driverName}</td>
            {row.legPoints.map((points, i) => (
              <td
                key={rounds.scoredRounds[i]}
                className={cn(CELL, 'text-right tabular-nums', !row.counted[i] && 'text-muted-foreground line-through')}
              >
                {points}
              </td>
            ))}
            <td className={cn(CELL, 'text-right font-semibold tabular-nums')}>{row.points}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
