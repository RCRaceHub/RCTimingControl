// Streaming overlay for an OBS browser source (#29): the race in progress on a transparent page, with its
// running order, laps, last lap and race clock. Anonymous, like the other boards. It follows the race's STOMP
// timing and state topics (useBoardRace), and shows a small idle panel while no race is on track, so a blank page
// never looks like a broken overlay.
import { RowIconsProvider } from '@/components/RowIconsContext';
import { useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { cn } from '@/lib/utils';
import type { SponsorDto } from '@/lib/boardsApi';
import { fmtMs } from '@/lib/format';
import {
  BOARD_POLL_MS,
  heatBestLap,
  overlayDesignFromTheme,
  overlayQuery,
  parseEventParam,
  parseOverlayOptions,
  roundBestLap,
  towerWidthRem,
  tickerSegments,
  type TickerItem,
} from './boardFormat';
import { useBoardRace } from './useBoardRace';
import { useHighContrast } from '@/hooks/useHighContrast';
import { TqPace } from '@/components/TqPace';
import { OverlayTower, TOWER_WIDTH_CLASS, type ProjectedQualifying } from './OverlayTower';
import { useSectors } from '@/hooks/race-control/useSectors';
import { useGapView } from '@/hooks/useGapView';
import { useLivePositionSeries } from './useLivePositionSeries';
import { PositionChart } from '@/components/print/PositionChart';
import { TimingLegend, type LegendKind } from '@/components/TimingLegend';
import { useLapFlash } from '@/hooks/race-control/useLapFlash';
import { FinishedFlag } from '@/components/FinishedFlag';
import { LapProgressBar } from '@/components/LapProgressBar';
import { PaceIcon } from '@/components/PaceIcon';
import { FlyingLapIcon } from '@/components/RowBadges';
import { PositionArrow } from '@/components/PositionArrow';
import { RowStateIcon } from '@/components/StateIcon';
import { isClose } from '@/lib/lapProgress';
import { BATTLE_ROW_CLASS, BattleRowTag } from '@/components/BattleRowTag';
import { BattleStrip } from '@/components/BattleStrip';
import { DriverMark } from '@/components/DriverMark';
import { battleChasers } from '@/lib/battles';
import { useBattles } from '@/hooks/race-control/useBattles';
import { useBoardSettings } from '@/hooks/useBoardSettings';
import { useFeaturedDriver } from '@/hooks/useFeaturedDriver';
import { useRaceMedia } from '@/hooks/useRaceMedia';
import { FeaturedLowerThird } from './FeaturedLowerThird';
import { OverlayZones } from './OverlayZones';
import { OverlayClockPanel } from './OverlayClockPanel';
import { useBoardRaceClock } from '@/hooks/useBoardRaceClock';
import type { LiveTimingRowDto } from '@/lib/raceControlApi';
import { useBoardSponsorsQuery, useLiveQualifyingQuery, useDefaultOverlayThemeQuery, useOverlayThemeQuery, useRaceClockQuery, useRaceHighlightsQuery, useRoundFastestQuery, useTickerQuery } from '@/hooks/useBoardQueries';

const THEMES = {
  dark: {
    panel: 'dark bg-slate-950/80 text-white',
    muted: 'text-slate-300',
    row: 'border-white/10',
    position: 'bg-white/15',
  },
  light: {
    panel: 'bg-white/85 text-slate-950',
    muted: 'text-slate-600',
    row: 'border-slate-900/10',
    position: 'bg-slate-900/10',
  },
};

/** Clears the page background while the overlay is shown, so OBS sees through everything but the panel. */
function useTransparentPage() {
  useEffect(() => {
    const html = document.documentElement;
    const body = document.body;
    const before = [html.style.background, body.style.background];
    html.style.background = 'transparent';
    body.style.background = 'transparent';
    return () => {
      html.style.background = before[0];
      body.style.background = before[1];
    };
  }, []);
}

/** How often the projected qualifying places are re-read, like the Live top screen. */
const LIVE_QUALIFYING_POLL_MS = 3000;

/** How long each ticker stat stays up before the next one rolls in. */
const TICKER_MS = 5000;

/** Rolls through the heat's fastest lap and the round's fastest lap, one stat at a time. */
function StatsTicker({
  rows,
  raceId,
  mutedClass,
  rowClass,
}: {
  rows: LiveTimingRowDto[];
  raceId: number;
  mutedClass: string;
  rowClass: string;
}) {
  const { data: round } = useRoundFastestQuery(raceId, { intervalMs: BOARD_POLL_MS * 6 });
  const [tick, setTick] = useState(0);
  useEffect(() => {
    const timer = setInterval(() => setTick(t => t + 1), TICKER_MS);
    return () => clearInterval(timer);
  }, []);

  const heatBest = heatBestLap(rows);
  // The round's fastest includes this heat, which has no snapshot until it finishes
  const roundBest = roundBestLap(heatBest, round);

  const stats: Array<[string, string]> = [];
  if (heatBest) stats.push(['Fastest lap', `${fmtMs(heatBest.lapMs)} · ${heatBest.driverName}`]);
  if (roundBest) stats.push(['Round fastest', `${fmtMs(roundBest.lapMs)} · ${roundBest.driverName}`]);
  if (stats.length === 0) return null;

  const [label, value] = stats[tick % stats.length];
  return (
    <div
      className={cn('flex items-baseline gap-2 border-t px-5 py-2 text-lg [contain:inline-size]', rowClass)}
      aria-label="Race stats"
      aria-live="off"
    >
      <span className={cn('text-sm uppercase tracking-wide', mutedClass)}>{label}</span>
      <span className="min-w-0 flex-1 truncate font-semibold tabular-nums">{value}</span>
    </div>
  );
}

/** Seconds a ticker takes per character to cross the screen: slow enough to read, long text just takes longer. */
const TICKER_SECONDS_PER_CHAR = 0.22;
const TICKER_MIN_SECONDS = 24;
/** What the wide gap and separator between two ticker items count for when timing the scroll, in characters. */
const TICKER_GAP_CHARS = 8;

/**
 * A strip along the foot of the page that scrolls the next race, who is on its grid and marshalling, the class
 * top qualifiers and the fastest lap of the round, as far as the page address switches each on. It stays up
 * between races, when "next" is what people want. Renders nothing when there is nothing to say.
 */
function OverlayTicker({
  eventId,
  raceId,
  rows,
  items,
  panelClass,
  separatorImage,
}: {
  eventId: number | null;
  raceId: number | null;
  rows: LiveTimingRowDto[];
  items: Set<TickerItem>;
  panelClass: string;
  /** The address of an image between items instead of the diamond; null keeps the diamond. */
  separatorImage: string | null;
}) {
  const { data: ticker } = useTickerQuery(eventId, {
    intervalMs: BOARD_POLL_MS * 4,
    enabled: (['next', 'drivers', 'marshals', 'tq'] as const).some(item => items.has(item)),
  });
  const { data: round } = useRoundFastestQuery(raceId, { intervalMs: BOARD_POLL_MS * 6, enabled: items.has('fastest') });
  const { data: highlights } = useRaceHighlightsQuery(raceId, {
    intervalMs: BOARD_POLL_MS * 4,
    enabled: items.has('gain') || items.has('loss') || items.has('pace'),
  });
  const segments = tickerSegments(items, ticker, roundBestLap(heatBestLap(rows), round), highlights);
  // After the first pass, new text waits for the line to finish crossing the screen, so a change never makes it
  // jump mid-scroll
  const [shown, setShown] = useState<string[] | null>(null);
  if (segments.length === 0) return null;
  const display = shown ?? segments;
  const length = display.reduce((sum, segment) => sum + segment.length + TICKER_GAP_CHARS, 0);
  return (
    <div
      className={cn('overflow-hidden py-3 font-sans text-3xl font-semibold', panelClass)}
      aria-label="Ticker"
    >
      <span
        className="ticker-scroll"
        style={{ animationDuration: `${Math.max(TICKER_MIN_SECONDS, length * TICKER_SECONDS_PER_CHAR)}s` }}
        onAnimationIteration={() => setShown(segments)}
      >
        {display.map((segment, index) => (
          <span key={index}>
            {index > 0 && (
              <span className="mx-16 inline-flex items-center align-middle opacity-50" aria-hidden="true">
                {separatorImage ? <img src={separatorImage} alt="" className="h-9 w-auto max-w-[8rem] object-contain" /> : '◆'}
              </span>
            )}
            {segment}
          </span>
        ))}
      </span>
    </div>
  );
}

/** The height of the sponsor bar. */
const SPONSOR_BAR_REM = 6;
/** How fast the belt moves, in pixels a second, whatever the logos' widths. */
const SPONSOR_BELT_PX_PER_SECOND = 80;

/**
 * A bar along the foot of the page with the event's sponsors, scrolling left like a conveyor belt: logos, or the name
 * where a sponsor has no logo, each followed by the same gap, including where the list loops. One pass of the list is
 * measured and repeated until a lap is at least as wide as the bar, so it is never empty on a wide screen; the lap is
 * drawn twice and slid by exactly one lap (see `sponsor-belt` in `index.css`), so the loop has no jump. Only the first
 * pass is read out to screen readers. With reduced motion it stops and shows one pass. Renders nothing when the event
 * has no sponsors.
 */
function SponsorBar({ sponsors, panelClass }: { sponsors: SponsorDto[]; panelClass: string }) {
  const barRef = useRef<HTMLDivElement>(null);
  const passRef = useRef<HTMLDivElement>(null);
  const [fit, setFit] = useState({ copies: 1, seconds: 30 });
  const hasSponsors = sponsors.length > 0;
  useEffect(() => {
    const bar = barRef.current;
    const pass = passRef.current;
    if (!bar || !pass || typeof ResizeObserver === 'undefined') return;
    const measure = () => {
      if (pass.offsetWidth === 0) return;
      const copies = Math.max(1, Math.ceil(bar.clientWidth / pass.offsetWidth));
      setFit({ copies, seconds: (pass.offsetWidth * copies) / SPONSOR_BELT_PX_PER_SECOND });
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(bar);
    observer.observe(pass);
    return () => observer.disconnect();
  }, [hasSponsors, sponsors]);
  if (!hasSponsors) return null;
  const renderPass = (key: string, hidden: boolean) => (
    <div key={key} className="flex shrink-0" aria-hidden={hidden || undefined}>
      {sponsors.map(sponsor => (
        <div key={`${key}-${sponsor.id}`} className="flex shrink-0 items-center pr-12">
          {sponsor.logoUrl ? (
            <img src={sponsor.logoUrl} alt={hidden ? '' : sponsor.name} className="h-[4.5rem] w-auto max-w-[14rem] object-contain" />
          ) : (
            <span className="whitespace-nowrap text-3xl font-bold">{sponsor.name}</span>
          )}
        </div>
      ))}
    </div>
  );
  const repeats = (copy: number) =>
    Array.from({ length: fit.copies }, (_, rep) => renderPass(`${copy}-${rep}`, true)).slice(copy === 0 ? 1 : 0);
  return (
    <div
      ref={barRef}
      role="region"
      className={cn('flex items-center overflow-hidden font-sans', panelClass)}
      style={{ height: `${SPONSOR_BAR_REM}rem` }}
      aria-label="Sponsors"
    >
      <div className="sponsor-belt flex w-max shrink-0" style={{ animationDuration: `${fit.seconds}s` }}>
        <div ref={passRef} className="flex shrink-0">
          {sponsors.map(sponsor => (
            <div key={sponsor.id} className="flex shrink-0 items-center pr-12">
              {sponsor.logoUrl ? (
                <img src={sponsor.logoUrl} alt={sponsor.name} className="h-[4.5rem] w-auto max-w-[14rem] object-contain" />
              ) : (
                <span className="whitespace-nowrap text-3xl font-bold">{sponsor.name}</span>
              )}
            </div>
          ))}
        </div>
        {repeats(0)}
        <div className="sponsor-belt-repeat flex" aria-hidden="true">{repeats(1)}</div>
      </div>
    </div>
  );
}

/** How often an overlay opened with `?look=ID` re-reads its theme, so an edit in the designer shows on stream. */
const THEME_POLL_MS = 15000;

/**
 * The options the overlay draws with. With `?look=ID` they come from that saved theme (only `event` still comes from the
 * address, as a theme does not pick an event); while the theme loads, or if it is gone, the address's own options apply.
 * An address with nothing but (at most) `event` is the plain link, and opens the club's default theme when one is set.
 */
function useOverlayParams(): { searchParams: URLSearchParams; lookId: number | null } {
  const [searchParams] = useSearchParams();
  const lookId = parseEventParam(searchParams.get('look'));
  const plain = lookId === null && [...searchParams.keys()].every((key) => key === 'event');
  const { data: chosen } = useOverlayThemeQuery(lookId, { intervalMs: THEME_POLL_MS });
  const { data: defaultLook } = useDefaultOverlayThemeQuery(plain, { intervalMs: THEME_POLL_MS });
  const look = chosen ?? (plain ? defaultLook : null);
  return useMemo(() => {
    if (!look) return { searchParams, lookId };
    const design = { ...overlayDesignFromTheme(look.design), eventId: parseEventParam(searchParams.get('event')) };
    return { searchParams: new URLSearchParams(overlayQuery(design)), lookId: look.id };
  }, [look, searchParams, lookId]);
}

export default function OverlayBoard() {
  // The theme the overlay draws with (opened with, or the club's default), whose own sponsors replace the event's when it has any
  const { searchParams, lookId } = useOverlayParams();
  const settings = useBoardSettings();
  const {
    eventId, top, showClass, theme, showChart, tickerItems, showSponsors, layout, showQualifying, showBumpLine, showTqPace, showClassTags, showHeadshots, showCarColours, showSectors, gap,
    gapEverySeconds, separatorImage, showPredicted, showBars, showArrows, closeMs, showBattles, battleStyle, lowerThird, showLegend, highContrast, rowIcons, placement, free, overrunColour,
  } = parseOverlayOptions(searchParams, settings.closeGapMs);
  useHighContrast(highContrast);
  const colours = THEMES[theme];
  const gapView = useGapView(gap, gapEverySeconds);
  // The laps column takes turns between laps done and predicted laps on the same period as the gap
  const lapsView = useGapView('auto', gapEverySeconds);
  useTransparentPage();

  const { nowNext, isError, currentRace: race, raceId, rows: allRows } = useBoardRace(eventId);
  const { data: clock, dataUpdatedAt: clockReadAt } = useRaceClockQuery(raceId, { intervalMs: BOARD_POLL_MS });

  const battleGroups = useBattles(showBattles || lowerThird === 'battle' || lowerThird === 'both' ? raceId : null);
  // The grid is bunched up until the field has spread out, so no battle call-outs before a lap has been counted
  const lapCounted = allRows.some(row => row.lapsCompleted >= 1);
  const battleShowing = showBattles && lapCounted && race?.status === 'RUNNING';
  // The chasing car's row, when battles are to show on the rows (#681)
  const battleRows = battleShowing && battleStyle !== 'panel' ? battleChasers(battleGroups) : undefined;
  const featuredEntryId = useFeaturedDriver(raceId, lowerThird);
  // Only the tower draws sectors, and only when asked, so no request is made otherwise
  const sectors = useSectors(showSectors && layout === 'tower' ? raceId : null);
  const media = useRaceMedia(lowerThird === 'off' && !showHeadshots && !showCarColours ? null : raceId);
  const legendKinds: LegendKind[] = ['lap', ...(closeMs > 0 ? ['close' as const] : []), ...(showBars ? ['pace' as const] : []), ...(layout === 'tower' ? ['status' as const] : [])];
  const clockState = useBoardRaceClock(raceId, clock, clockReadAt);
  const clockBlock = (
    <OverlayClockPanel
      race={race ?? null}
      nextLabel={nowNext?.nextRace?.label ?? null}
      autoRun={nowNext?.autoRun}
      clock={clockState}
      panelClass={colours.panel}
      mutedClass={colours.muted}
      overrunColour={overrunColour}
    />
  );
  const rows = allRows.slice(0, top);
  // Judged on the whole field, so a driver below the cut-off still keeps their lap history
  const lapFlash = useLapFlash(allRows);
  const chartSeries = useLivePositionSeries(raceId, allRows, showChart);
  const tickerEventId = eventId ?? nowNext?.eventId ?? null;
  // Where each driver stands in the event's qualifying table if this heat ended now, refreshed with every lap
  const isQualifier = race?.roundType === 'QUALIFIER';
  const { data: liveQualifying } = useLiveQualifyingQuery(tickerEventId, {
    intervalMs: LIVE_QUALIFYING_POLL_MS,
    enabled: (showQualifying || showTqPace) && isQualifier && layout === 'tower',
  });
  const raceIdNow = race?.raceId ?? null;
  const qualifying = useMemo(() => {
    if (!showQualifying || raceIdNow === null || liveQualifying?.raceId !== raceIdNow) return undefined;
    return new Map<number, ProjectedQualifying>(
      liveQualifying.rows.map(r => [r.entryId, { position: r.position, previousPosition: r.previousPosition }]),
    );
  }, [liveQualifying, raceIdNow, showQualifying]);
  const tqRow = liveQualifying?.raceId === raceIdNow ? liveQualifying?.rows[0] : undefined;
  const { data: sponsors = [] } = useBoardSponsorsQuery(tickerEventId, lookId, { intervalMs: BOARD_POLL_MS * 12, enabled: showSponsors });
  const sponsorsShowing = showSponsors && sponsors.length > 0;

  const ticker = (raceIdForTicker: number | null, tickerRows: LiveTimingRowDto[]) => (
    <OverlayTicker
      eventId={tickerEventId}
      raceId={raceIdForTicker}
      rows={tickerRows}
      items={tickerItems}
      panelClass={colours.panel}
      separatorImage={separatorImage}
    />
  );
  const sponsorBar = sponsorsShowing ? <SponsorBar sponsors={sponsors} panelClass={colours.panel} /> : null;

  if (!race) {
    const upcoming = nowNext?.nextRace?.label;
    const message = nowNext?.eventName
      ? 'No race on track'
      : isError
        ? 'Waiting for the timing server'
        : 'No event in progress';
    return (
      <OverlayZones
        placement={placement}
        free={free}
        blocks={{
          tower: (
            <section
              className={cn('inline-block max-w-[26rem] rounded-lg px-4 py-2 font-sans shadow-lg', colours.panel)}
              aria-label="Live timing overlay"
            >
              <p className="text-sm font-semibold">{message}</p>
              {upcoming && <p className={cn('truncate text-xs', colours.muted)}>Next: {upcoming}</p>}
            </section>
          ),
          clock: clockBlock,
          ticker: ticker(null, []),
          sponsors: sponsorBar,
        }}
      />
    );
  }

  const towerBlock = (
    <section
      className={cn(layout === 'tower' ? TOWER_WIDTH_CLASS : 'w-[26rem]', 'overflow-hidden rounded-lg font-sans shadow-lg', colours.panel)}
      style={layout === 'tower' && sectors.sectorCount > 0 ? { width: `${towerWidthRem(sectors.sectorCount)}rem` } : undefined}
      aria-label="Live timing overlay"
    >
      <header className="flex items-center gap-3 px-4 py-2.5">
        {showClass && <h1 className="min-w-0 flex-1 truncate text-xl font-semibold">{race.label}</h1>}
        <div className={cn('flex items-center gap-2', !showClass && 'flex-1 justify-between')}>
          {race.status === 'STOPPED' && (
            <span className="rounded bg-red-600 px-2 py-0.5 text-sm font-bold uppercase text-white">Stopped</span>
          )}
        </div>
      </header>
      {rows.length > 0 && layout === 'tower' && (
        <OverlayTower
          rows={rows}
          allRows={allRows}
          colours={colours}
          lapFlash={lapFlash}
          closeMs={closeMs}
          showArrows={showArrows && race.finalLetter !== null}
          classTags={showClassTags}
          media={media}
          showHeadshots={showHeadshots}
          showCarColours={showCarColours}
          bumpUpPlaces={showBumpLine ? race.bumpUpPlaces ?? 0 : 0}
          showBars={showBars && race.status === 'RUNNING'}
          predicted={showPredicted && clock?.remainingMs != null}
          qualifying={qualifying}
          qualifyingFinal={liveQualifying?.phase === 'FINISHED'}
          gap={gapView.view}
          gapFading={gapView.fading}
          lapsView={lapsView.view === 'int' ? 'laps' : 'predicted'}
          lapsFading={lapsView.fading}
          battles={battleRows}
          sectors={sectors}
        />
      )}
      {showTqPace && isQualifier && layout === 'tower' && race.status === 'RUNNING' && (
        <TqPace
          leader={allRows[0]}
          tq={tqRow}
          className={cn('px-2 py-1 text-[11px] font-semibold', colours.muted)}
        />
      )}
      {rows.length > 0 && layout === 'table' && (
        <table className="w-full text-sm" aria-label="Running order">
          <thead className="sr-only">
            <tr>
              <th>Position</th>
              <th>Car</th>
              <th>Driver</th>
              <th>Laps</th>
              <th>Total time</th>
              <th>Last lap</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(row => {
              const flash = lapFlash.get(row.entryId);
              const close = isClose(row, closeMs);
              const battle = battleRows?.get(row.entryId);
              return (
                <tr
                  key={row.entryId}
                  data-close={close || undefined}
                  className={cn(
                    'border-t transition-colors',
                    colours.row,
                    close && !flash && 'bg-amber-500/25',
                    battle && BATTLE_ROW_CLASS,
                    flash === 'race-best' && 'bg-purple-500/40',
                    flash === 'personal-best' && 'bg-blue-500/40',
                    flash === 'improving' && 'bg-green-500/40',
                    flash === 'slow' && 'bg-red-500/40',
                  )}
                >
                  <td className="w-10 py-1 pl-3">
                    <span
                      className={cn(
                        'inline-flex h-6 w-6 items-center justify-center rounded font-bold tabular-nums',
                        colours.position,
                      )}
                    >
                      {row.position}
                    </span>
                  </td>
                  <td className="w-8 py-1 pr-1 text-right tabular-nums">{row.carNumber ?? ''}</td>
                  <td className="max-w-0 truncate py-1 pr-2 font-medium">
                    <DriverMark
                      media={media.get(row.entryId)}
                      classColour={row.classColour}
                      headshot={showHeadshots}
                      colours={showCarColours}
                      imageClassName="h-5 w-5"
                    />
                    {row.driverName}
                    <RowStateIcon flash={flash} close={close} className="ml-1" />
                    {showBars && race.status === 'RUNNING' && <PaceIcon row={row} className="ml-1" />}
                    <FlyingLapIcon row={row} className="ml-1" />
                    {battle && <BattleRowTag link={battle} className="ml-2 inline-flex align-middle text-xs" />}
                    {showArrows && race.finalLetter !== null && <PositionArrow row={row} />}
                    {row.finished && <FinishedFlag className="ml-1" />}
                    {showBars && race.status === 'RUNNING' && <LapProgressBar row={row} className="mt-0.5 h-1" />}
                  </td>
                  <td className="w-12 py-1 pr-2 text-right tabular-nums">{row.lapsCompleted}</td>
                  <td className={cn('w-20 py-1 pr-2 text-right tabular-nums', colours.muted)}>
                    {fmtMs(row.totalTimeMs)}
                  </td>
                  <td className={cn('w-20 py-1 pr-4 text-right tabular-nums', colours.muted)}>
                    {fmtMs(row.lastLapMs)}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
      {showLegend && rows.length > 0 && (
        <TimingLegend kinds={legendKinds} className={cn('border-t px-4 py-1.5 text-[10px]', colours.row, colours.muted)} />
      )}
    </section>
  );

  // Battles and fastest laps sit apart from the tower; the panel hides itself while neither has anything to show.
  // It widens to keep each battle on one line, and the stats row ignores its own text width so rolling stats
  // don't resize the panel
  const battlesBlock = (
    <section
      className={cn(
        'w-max min-w-[32rem] max-w-full overflow-hidden rounded-lg font-sans shadow-lg empty:hidden [&>*:first-child]:border-t-0',
        colours.panel,
      )}
      aria-label="Battles and fastest laps"
    >
      {battleShowing && battleStyle !== 'rows' && (
        <BattleStrip
          groups={battleGroups}
          mark={showHeadshots || showCarColours ? (car) => (
            <DriverMark media={media.get(car.entryId)} headshot={showHeadshots} colours={showCarColours} imageClassName="h-6 w-6" />
          ) : undefined}
          className={cn('border-l-8 border-l-amber-400 px-5 py-3 text-2xl [&>*]:flex-nowrap [&>*]:whitespace-nowrap [&>*+*]:mt-1.5', colours.row)} />
      )}
      <StatsTicker rows={allRows} raceId={race.raceId} mutedClass={colours.muted} rowClass={colours.row} />
    </section>
  );
  const chartBlock =
    showChart && chartSeries.length > 0 ? (
      <section className={cn('w-[28rem] rounded-lg px-3 py-2 font-sans shadow-lg', colours.panel)} aria-label="Position chart">
        <PositionChart series={chartSeries} />
      </section>
    ) : null;

  return (
    <RowIconsProvider shown={rowIcons}>
    <OverlayZones
      placement={placement}
      free={free}
      blocks={{
        tower: towerBlock,
        clock: clockBlock,
        battles: battlesBlock,
        chart: chartBlock,
        lowerThird: (
          <FeaturedLowerThird
            entryId={featuredEntryId}
            rows={allRows}
            media={media}
            panelClass={colours.panel}
            mutedClass={colours.muted}
          />
        ),
        ticker: ticker(race.raceId, allRows),
        sponsors: sponsorBar,
      }}
    />
    </RowIconsProvider>
  );
}
