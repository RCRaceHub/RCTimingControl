// Anonymous spectator board for a venue TV: the event's sponsor logos, one at a time (or six in a grid), fading from one
// to the next. The screens show it by themselves when racing is quiet (the screens sponsors hook), and an official can
// add it to a playlist or "Show a page". Options: `event=ID`, `seconds=N` (2 to 60, default 8), `layout=grid`.
import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { BoardShell, BoardMessage, BoardUnreachable } from './BoardShell';
import { BOARD_POLL_MS, parseEventParam, parseSeconds, sponsorPages } from './boardFormat';
import { useNowNextQuery, useSponsorsPageQuery } from '@/hooks/useBoardQueries';
import { formatCountdown, useCountdown } from '@/lib/useCountdown';
import type { SponsorDto } from '@/lib/boardsApi';

function Logo({ sponsor, large }: { sponsor: SponsorDto; large: boolean }) {
  return (
    <div className="flex flex-col items-center justify-center gap-6 text-center">
      {sponsor.logoUrl ? (
        <img src={sponsor.logoUrl} alt={`${sponsor.name} logo`} className={large ? 'max-h-[45vh] max-w-[70vw] object-contain' : 'max-h-[20vh] max-w-full object-contain'} />
      ) : (
        <p className={large ? 'text-7xl font-bold' : 'text-4xl font-bold'}>{sponsor.name}</p>
      )}
      {large && sponsor.logoUrl && <p className="text-4xl font-semibold text-slate-300">{sponsor.name}</p>}
    </div>
  );
}

export default function SponsorsBoard() {
  const [searchParams] = useSearchParams();
  const eventId = parseEventParam(searchParams.get('event'));
  const seconds = parseSeconds(searchParams.get('seconds'));
  const grid = searchParams.get('layout')?.toLowerCase() === 'grid';
  const { data: sponsors, isPending, isError } = useSponsorsPageQuery(eventId, { intervalMs: BOARD_POLL_MS });
  const { data: nowNext } = useNowNextQuery(eventId, { intervalMs: BOARD_POLL_MS });
  const [page, setPage] = useState(0);

  const pages = sponsorPages(sponsors ?? [], grid);
  useEffect(() => {
    if (pages.length < 2) return;
    const timer = setInterval(() => setPage(p => p + 1), seconds * 1000);
    return () => clearInterval(timer);
  }, [pages.length, seconds]);

  const autoRun = nowNext?.autoRun;
  const left = useCountdown(autoRun?.phase === 'WAITING' ? autoRun.startAt : null, autoRun?.serverTime);
  const next = nowNext?.nextRace ?? null;

  if (isPending) {
    return <BoardShell><BoardMessage>Loading…</BoardMessage></BoardShell>;
  }
  if (isError && !sponsors) {
    return <BoardUnreachable />;
  }
  const eventName = nowNext?.eventName;
  if (pages.length === 0) {
    return <BoardShell eventName={eventName}><BoardMessage>Thank you for racing</BoardMessage></BoardShell>;
  }
  const current = pages[page % pages.length];
  return (
    <BoardShell eventName={eventName}>
      <div key={page % pages.length} data-testid="sponsors-page"
        className="flex min-h-[60vh] flex-1 items-center justify-center animate-in fade-in duration-700">
        {grid ? (
          <div className="grid w-full grid-cols-3 items-center gap-x-10 gap-y-14">
            {current.map(s => <Logo key={s.id} sponsor={s} large={false} />)}
          </div>
        ) : (
          <Logo sponsor={current[0]} large />
        )}
      </div>
      {next && (
        <p className="text-center text-3xl text-amber-300 lg:text-4xl" data-testid="sponsors-next">
          Next: {next.label}{left != null && left > 0 ? ` · starts in ${formatCountdown(left)}` : ''}
        </p>
      )}
    </BoardShell>
  );
}
