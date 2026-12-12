// Open practice times on a driver's phone (experimental switch publicPractice): the running session's table by
// name, with a box that highlights the driver's own row. Names only; the server never sends transponder numbers.
import { useState } from 'react';
import { Loader2, X } from 'lucide-react';

import { Badge } from '@/components/ui/badge';
import { Input } from '@/components/ui/input';
import { QueryError } from '@/components/QueryError';
import { usePublicExperiments } from '@/hooks/usePublicExperimentFlag';
import { usePublicPractice } from '@/hooks/usePublicPractice';
import { nameMatches } from '@/hooks/useMyName';
import { fmtMs } from '@/lib/format';
import { cn } from '@/lib/utils';

export default function PublicPracticePage() {
  const experiments = usePublicExperiments();
  const on = experiments.data?.on.includes('publicPractice') === true;
  const { data, isPending, isError, refetch } = usePublicPractice(on);
  const [typed, setTyped] = useState('');

  if (experiments.isPending) {
    return <div className="flex justify-center py-16"><Loader2 className="h-8 w-8 animate-spin text-primary" /></div>;
  }
  if (experiments.isError) {
    return <QueryError variant="page" message="Could not check whether practice times are on."
                       onRetry={experiments.refetch} />;
  }
  if (!on) {
    return <p className="p-6 text-center text-muted-foreground">Practice times are not switched on at this club.</p>;
  }
  if (isPending) {
    return <div className="flex justify-center py-16"><Loader2 className="h-8 w-8 animate-spin text-primary" /></div>;
  }
  if (isError || !data) return <QueryError variant="page" message="Could not load practice times." onRetry={refetch} />;

  const n = data.bestLapN ?? 5;
  return (
    <main className="mx-auto max-w-2xl p-3 pb-24">
      <h1 className="text-lg font-semibold">Open practice</h1>
      {data.status === 'NONE' ? (
        <p className="py-8 text-center text-muted-foreground">No practice has run yet today.</p>
      ) : (
        <>
          <p className="mb-2 flex items-center gap-2 text-sm text-muted-foreground">
            {data.sessionName}
            {data.status === 'RUNNING'
              ? <Badge className="bg-success/15 text-success">Running</Badge>
              : <Badge variant="outline">Ended</Badge>}
          </p>
          <div className="mb-3 flex items-center gap-2">
            <Input aria-label="Find my name" placeholder="Find my name…" value={typed}
                   onChange={e => setTyped(e.target.value)} className="max-w-xs" />
            {typed && (
              <button type="button" aria-label="Clear my name" onClick={() => setTyped('')}
                      className="text-muted-foreground">
                <X className="h-4 w-4" />
              </button>
            )}
          </div>
          {data.rows.length === 0 ? (
            <p className="py-8 text-center text-muted-foreground">Waiting for named drivers…</p>
          ) : (
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b text-left text-xs text-muted-foreground">
                  <th className="py-1 pr-2">Pos</th>
                  <th className="pr-2">Driver</th>
                  <th className="pr-2 text-right">Laps</th>
                  <th className="pr-2 text-right">Best</th>
                  <th className="pr-2 text-right" title={`Best average over ${n} consecutive laps`}>Best {n}</th>
                  <th className="text-right">Last</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map(r => (
                  <tr key={`${r.position}-${r.name}`}
                      className={cn('border-b', nameMatches(typed, r.name) && 'bg-primary/15 font-semibold')}>
                    <td className="py-1.5 pr-2">{r.position}</td>
                    <td className="pr-2">{r.name}</td>
                    <td className="pr-2 text-right tabular-nums">{r.laps}</td>
                    <td className="pr-2 text-right tabular-nums">{fmtMs(r.bestLapMs)}</td>
                    <td className="pr-2 text-right tabular-nums">{fmtMs(r.bestConsecutiveNMs)}</td>
                    <td className="text-right tabular-nums">{fmtMs(r.lastLapMs)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </main>
  );
}
