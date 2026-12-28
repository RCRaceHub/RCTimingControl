import type { CSSProperties } from 'react';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';
import { fmtMs, gapLabel } from '@/lib/format';
import { FinishedFlag } from '@/components/FinishedFlag';
import { LapProgressBar } from '@/components/LapProgressBar';
import { RowMarkers } from '@/components/RowBadges';
import { PaceIcon } from '@/components/PaceIcon';
import { PredictedLaps } from '@/components/PredictedLaps';
import { PositionArrow } from '@/components/PositionArrow';
import { RowStateIcon } from '@/components/StateIcon';
import { isClose, signalLostIds } from '@/lib/lapProgress';
import { CarThumb } from '@/components/CarThumb';
import type { RaceMediaDto } from '@/lib/boardsApi';
import { cn } from '@/lib/utils';
import { TimingLegend, type LegendKind } from '@/components/TimingLegend';
import { NO_SECTORS, sectorTone, type SectorBoard } from '@/lib/sectors';
import { gapText, scaledRowHeight } from './boardFormat';

const NO_SIGNAL_IDS: ReadonlySet<number> = new Set();

interface BoardLiveTableProps {
  rows: LiveTimingRowDto[];
  /** Show each car's lap bar and pace icon (the race is running); omitted to leave them out. */
  showBars?: boolean;
  /** A car this close behind the one ahead, in milliseconds, is marked; 0 or less turns the mark off. */
  closeMs?: number;
  /** Show the places gained or lost against the grid beside each position; for finals. */
  showArrows?: boolean;
  /** Adds a column of the laps each car is on course to finish with, for a timed race. */
  predicted?: boolean;
  /** Car photos by entry id, shown beside the driver's name (#521); omitted or empty leaves the rows as they were. */
  media?: Map<number, RaceMediaDto>;
  /**
   * Sector times where the club has split decoders (#676): one column per sector after Best, each car's latest lap,
   * the fastest of anyone in purple and the car's own best in green. Omitted, or with no sectors, adds no columns.
   */
  sectors?: SectorBoard;
  /** Show the key to the close-running tint under the table (`legend=hide` on the address turns it off). */
  showLegend?: boolean;
  /**
   * Car photos in a column of their own, with the row height (and so the photo) sized to the number of cars so a
   * whole heat takes its share of the screen: rows of about 85 px for 10 cars before the board shrinks to fit,
   * larger for a small heat. Off keeps the small photo beside the name (experiment {@code liveCarImages}).
   */
  scaleImages?: boolean;
}

/**
 * The live timing table of a board: the order with each car's laps, last and best lap, the gap to the car ahead
 * and to the leader, a marker on cars running close, and (given {@code showBars}) a bar for how far each car is
 * round its lap against its average. With {@code predicted} it adds the laps each car is on course to finish
 * with; {@code showArrows} adds an arrow for places gained or lost since the grid, for finals (#479).
 */
export function BoardLiveTable({ rows, showBars = false, closeMs = 0, showArrows = false, predicted = false, media, sectors = NO_SECTORS, showLegend = false, scaleImages = false }: BoardLiveTableProps) {
  const sectorRows = new Map(sectors.rows.map((r) => [r.entryId, r]));
  const sectorIndexes = Array.from({ length: sectors.sectorCount }, (_, i) => i);
  const legendKinds: LegendKind[] = showLegend
    ? [...(closeMs > 0 ? ['close' as const] : []), ...(showBars ? ['pace' as const] : []), ...(showBars ? ['status' as const] : [])]
    : [];
  const noSignal = showBars ? signalLostIds(rows) : NO_SIGNAL_IDS;
  return (
    <>
      <table
        className="w-full text-2xl lg:text-4xl"
        aria-label="Live timing"
        style={scaleImages ? ({ '--row-h': scaledRowHeight(rows.length) } as CSSProperties) : undefined}
      >
        <thead>
          <tr className="border-b border-slate-700 text-left text-lg text-slate-400 lg:text-2xl">
            <th className="py-2 pr-4">Pos</th>
            <th className="py-2 pr-4">Car</th>
            {scaleImages && <th className="py-2 pr-4">Photo</th>}
            <th className="py-2 pr-4">Driver</th>
            <th className="py-2 pr-4 text-right">Laps</th>
            {predicted && <th className="py-2 pr-4 text-right" title="Laps the car is on course to finish with">Pred laps</th>}
            <th className="py-2 pr-4 text-right">Total</th>
            <th className="py-2 pr-4 text-right">Last</th>
            <th className="py-2 pr-4 text-right">Best</th>
            {sectorIndexes.map((i) => (
              <th key={i} className="py-2 pr-4 text-right">S{i + 1}</th>
            ))}
            <th className="py-2 pr-4 text-right">Interval</th>
            <th className="py-2 text-right">Leader</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            const close = isClose(row, closeMs);
            return (
            <tr
              key={row.entryId}
              className={cn('border-b border-slate-800', scaleImages && 'h-[var(--row-h)]', close && 'bg-amber-500/20', noSignal.has(row.entryId) && 'opacity-50')}
              data-close={close || undefined}
            >
              <td className="py-3 pr-4 font-bold tabular-nums">{row.position}{showArrows && <PositionArrow row={row} />}</td>
              <td className="py-3 pr-4 tabular-nums">{row.carNumber ?? '—'}</td>
              {scaleImages && (
                <td className="py-1 pr-4">
                  <CarThumb
                    url={media?.get(row.entryId)?.carPhotoUrl}
                    className="block h-[calc(var(--row-h)-0.5rem)] w-auto aspect-[16/10]"
                  />
                </td>
              )}
              <td className="py-3 pr-4 font-semibold">
                {!scaleImages && <CarThumb url={media?.get(row.entryId)?.carPhotoUrl} className="mr-3 h-10 w-16" />}
                {row.driverName}
                {/* This board has no lap flash, so only close gets an icon */}
                <RowStateIcon close={close} className="ml-3" />
                {showBars && !row.finished && <PaceIcon row={row} className="ml-2" />}
                <RowMarkers row={row} noSignal={noSignal.has(row.entryId)} className="ml-2" />
                {row.finished && <FinishedFlag />}
                {showBars && <LapProgressBar row={row} className="mt-1" />}
              </td>
              <td className="py-3 pr-4 text-right tabular-nums">{row.lapsCompleted}</td>
              {predicted && (
                <td className="py-3 pr-4 text-right tabular-nums text-slate-300">
                  <PredictedLaps row={row} />
                </td>
              )}
              <td className="py-3 pr-4 text-right tabular-nums">{fmtMs(row.totalTimeMs)}</td>
              <td className="py-3 pr-4 text-right tabular-nums">{fmtMs(row.lastLapMs)}</td>
              <td className="py-3 pr-4 text-right tabular-nums">{fmtMs(row.bestLapMs)}</td>
              {sectorIndexes.map((i) => {
                const sectorRow = sectorRows.get(row.entryId);
                const tone = sectorRow ? sectorTone(sectorRow, sectors, i) : 'normal';
                return (
                  <td
                    key={i}
                    data-sector-tone={tone}
                    className={cn(
                      'py-3 pr-4 text-right tabular-nums',
                      tone === 'overall-best' && 'font-bold text-purple-400',
                      tone === 'personal-best' && 'text-green-400',
                      !sectorRow && 'text-slate-500',
                    )}
                  >
                    {sectorRow ? fmtMs(sectorRow.lastMs[i]) : '—'}
                  </td>
                );
              })}
              <td className="py-3 pr-4 text-right tabular-nums text-slate-300">{gapText(row)}</td>
              <td className="py-3 text-right tabular-nums text-slate-300">{gapLabel(row.position, row.lapsDown, row.gapToLeaderMs)}</td>
            </tr>
            );
          })}
        </tbody>
      </table>
      {legendKinds.length > 0 && <TimingLegend kinds={legendKinds} size="board" className="mt-3 text-slate-400" />}
    </>
  );
}
