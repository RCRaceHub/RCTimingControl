// The Live Race screen for a venue TV: the race on track with its live timing table and the position chart (#410),
// who holds which place lap by lap. Anonymous like the other boards, and follows the race live through useBoardRace.
// Cars running close together show as a battles strip under the table (#505).
// Now and next keeps to the line-up and what is coming, so the timing and the chart live here.
import { RowIconsProvider } from '@/components/RowIconsContext';
import { rowIconsWithout } from '@/lib/rowIcons';
import { useSearchParams } from 'react-router-dom';
import { PositionChart } from '@/components/print/PositionChart';
import { ClassSwatch } from '@/components/ClassSwatch';
import { useBoardSettings } from '@/hooks/useBoardSettings';
import { useBattles } from '@/hooks/race-control/useBattles';
import { useSectors } from '@/hooks/race-control/useSectors';
import { BattleStrip } from '@/components/BattleStrip';
import { useRaceMedia } from '@/hooks/useRaceMedia';
import { BoardLiveTable } from './BoardLiveTable';
import { BoardRaceClock } from './BoardRaceClock';
import { BoardShell, BoardMessage, BoardUnreachable } from './BoardShell';
import { useHighContrast } from '@/hooks/useHighContrast';
import { BOARD_POLL_MS, parseEventParam, parseLiveRaceOptions, parseResultsHold } from './boardFormat';
import { useBoardRace } from './useBoardRace';
import { useLivePositionSeries } from './useLivePositionSeries';
import { useRaceClockQuery, useResultsBoardQuery } from '@/hooks/useBoardQueries';
import { useCountdown } from '@/lib/useCountdown';
import { BoardResultsTable } from './BoardResultsTable';
import { BoardLegsTable } from './BoardLegsTable';

export default function LiveRaceBoard() {
  const [searchParams] = useSearchParams();
  const eventId = parseEventParam(searchParams.get('event'));
  const { nowNext, isPending, isError, currentRace, raceId, rows } = useBoardRace(eventId);
  const series = useLivePositionSeries(raceId, rows);

  const settings = useBoardSettings();
  const { showBars, showArrows, showPredicted, closeMs, showBattles, showLegend, highContrast, rowIcons, overrunColour } = parseLiveRaceOptions(searchParams, settings.closeGapMs, rowIconsWithout(settings.hiddenRowIcons));
  useHighContrast(highContrast);
  const battleGroups = useBattles(showBattles ? raceId : null);
  const sectors = useSectors(raceId);
  const media = useRaceMedia(raceId);
  const { data: clock } = useRaceClockQuery(raceId, { intervalMs: BOARD_POLL_MS, enabled: showPredicted });

  // Between heats the last heat's results stay up until `resultsHoldMs` before the next heat is due (auto run's
  // countdown); with no countdown to go on they stay until the next heat is on track
  const autoRun = nowNext?.autoRun;
  const leftS = useCountdown(autoRun?.phase === 'WAITING' ? autoRun.startAt : null, autoRun?.serverTime);
  const resultsHoldMs = parseResultsHold(searchParams.get('results'));
  const lastRace = nowNext?.lastCompletedRace ?? null;
  // The next heat being called to the grid, or auto run having moved on, ends the hold for good
  const nextHeatCalled = nowNext?.nextRace?.status === 'GRID' || autoRun?.phase === 'RACING';
  const countdownOver = resultsHoldMs !== 0 && leftS !== null && leftS * 1000 <= (resultsHoldMs ?? 0);
  const holdResults = !currentRace && !!lastRace && resultsHoldMs !== null && !nextHeatCalled && !countdownOver;
  const { data: heldResults } = useResultsBoardQuery(nowNext?.eventId ?? eventId, {
    intervalMs: BOARD_POLL_MS,
    enabled: holdResults,
  });
  // Only the heat that just finished, never an earlier one left in the query cache
  const results = heldResults?.race?.raceId === lastRace?.raceId ? heldResults : undefined;

  if (isPending) {
    return (
      <BoardShell>
        <BoardMessage>Loading…</BoardMessage>
      </BoardShell>
    );
  }
  if (isError && !nowNext) {
    return <BoardUnreachable />;
  }
  if (!currentRace && holdResults && results?.race) {
    return (
      <BoardShell eventName={nowNext?.eventName}>
        <h1 className="text-4xl font-bold lg:text-6xl">
          <ClassSwatch colour={results.race.classColour} className="mr-3" />
          {results.race.label}
        </h1>
        <BoardResultsTable results={results.results} />
        {results.legs && <BoardLegsTable legs={results.legs} />}
        {nowNext?.nextRace && <BoardMessage>Next up: {nowNext.nextRace.label}</BoardMessage>}
      </BoardShell>
    );
  }
  if (!currentRace) {
    return (
      <BoardShell eventName={nowNext?.eventName}>
        <BoardMessage>
          {nowNext?.nextRace ? `Next up: ${nowNext.nextRace.label}` : 'No race on track'}
        </BoardMessage>
      </BoardShell>
    );
  }
  return (
    <RowIconsProvider shown={rowIcons}>
    <BoardShell eventName={nowNext?.eventName}>
      <div className="flex flex-wrap items-baseline justify-between gap-4">
        <h1 className="text-4xl font-bold lg:text-6xl">
          <ClassSwatch colour={currentRace.classColour} className="mr-3" />
          {currentRace.label}
        </h1>
        <BoardRaceClock raceId={raceId} overrunColour={overrunColour} className="ml-auto text-4xl lg:text-6xl" />
        <span
          className={
            currentRace.status === 'STOPPED'
              ? 'rounded bg-red-600 px-4 py-1 text-2xl font-bold lg:text-3xl'
              : 'rounded bg-green-600 px-4 py-1 text-2xl font-bold lg:text-3xl'
          }
        >
          {currentRace.status === 'STOPPED' ? 'Stopped' : 'Racing'}
        </span>
      </div>
      {rows.length > 0 ? (
        <BoardLiveTable
          rows={rows}
          media={media}
          sectors={sectors}
          showBars={showBars && currentRace.status === 'RUNNING'}
          closeMs={closeMs}
          showLegend={showLegend}
          scaleImages={settings.scaleCarImages}
          showArrows={showArrows && currentRace.finalLetter !== null}
          predicted={showPredicted && clock?.remainingMs != null}
        />
      ) : (
        <BoardMessage>Waiting for the first lap…</BoardMessage>
      )}
      {currentRace.status === 'RUNNING' && (
        <BattleStrip groups={battleGroups} className="rounded-lg bg-slate-800/60 px-6 py-3 text-2xl lg:text-3xl" />
      )}
      {series.length > 0 && (
        <div className="mx-auto w-full max-w-6xl">
          <PositionChart series={series} />
        </div>
      )}
    </BoardShell>
    </RowIconsProvider>
  );
}
