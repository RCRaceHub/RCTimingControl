// Anonymous spectator board for a venue TV (#1163): the next heats with their drivers and a tick beside each driver
// whose scrutineering checks are done. It never shows a failure, a note or a transponder, only who is checked.
import { useSearchParams } from 'react-router-dom';
import { BoardShell, BoardMessage, BoardUnreachable } from './BoardShell';
import { BOARD_POLL_MS, parseEventParam } from './boardFormat';
import { useScrutineeringBoardQuery } from '@/hooks/useBoardQueries';

export default function ScrutineeringBoard() {
  const [searchParams] = useSearchParams();
  const eventId = parseEventParam(searchParams.get('event'));
  const { data, isPending, isError } = useScrutineeringBoardQuery(eventId, { intervalMs: BOARD_POLL_MS });

  if (isPending) {
    return <BoardShell><BoardMessage>Loading…</BoardMessage></BoardShell>;
  }
  if (isError && !data) {
    return <BoardUnreachable />;
  }
  if (!data?.collecting) {
    return (
      <BoardShell eventName={data?.eventName ?? undefined}>
        <BoardMessage>Scrutineering is not being used for this event.</BoardMessage>
      </BoardShell>
    );
  }
  return (
    <BoardShell eventName={data.eventName ?? undefined} eventId={data.eventId ?? undefined}>
      <h1 className="text-4xl font-bold lg:text-6xl">Scrutineering</h1>
      <p className="text-xl text-slate-400 lg:text-2xl">A tick means the car has passed its checks.</p>
      {data.races.length === 0 ? (
        <BoardMessage>No heats to check yet.</BoardMessage>
      ) : (
        <div className="grid gap-6 lg:grid-cols-3">
          {data.races.map((race) => (
            <section key={race.label} className="rounded-lg bg-slate-900 p-4" aria-label={race.label}>
              <h2 className="mb-3 text-2xl font-semibold lg:text-3xl">{race.label}</h2>
              <ol className="space-y-1 text-xl lg:text-3xl">
                {race.drivers.map((d, i) => (
                  <li key={`${d.carNumber ?? ''}-${d.name}-${i}`} className="flex items-baseline gap-3">
                    <span className="w-8 tabular-nums text-slate-400">{i + 1}</span>
                    <span className="flex-1 font-semibold">{d.name}</span>
                    <span className="tabular-nums text-slate-400">{d.carNumber ?? ''}</span>
                    {d.checked ? (
                      <span className="w-8 text-center font-bold text-green-400" aria-label="Checked">✓</span>
                    ) : (
                      <span className="w-8 text-center text-slate-600" aria-label="Not yet checked">–</span>
                    )}
                  </li>
                ))}
              </ol>
            </section>
          ))}
        </div>
      )}
    </BoardShell>
  );
}
