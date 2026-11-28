import { useQuery } from '@tanstack/react-query';
import { getTransponderHints, type TransponderHintDto } from '@/lib/raceControlApi';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';

/**
 * Who might own an unknown transponder in a race (#836): earlier entries and practice namings, and the cars that have
 * not crossed the line yet. A failed lookup gives no hints, since it only helps the referee choose and must never stop
 * a link.
 */
export function useTransponderHints(raceId: number | null, transponderNumber: string, enabled = true) {
  const query = useQuery({
    queryKey: raceControlQueryKeys.transponderHints(raceId, transponderNumber),
    queryFn: () => getTransponderHints(raceId!, transponderNumber),
    enabled: enabled && (raceId ?? 0) > 0 && transponderNumber.length > 0,
    retry: false,
    // The dialog reuses this query, and a badge list can hold many numbers: do not refetch on every focus or mount.
    staleTime: 30_000,
  });
  const hints: TransponderHintDto[] = query.data ?? [];
  return { hints };
}
