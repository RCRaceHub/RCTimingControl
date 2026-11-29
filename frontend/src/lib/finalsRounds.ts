import type { FinalsRounds } from '@/lib/boardsApi';

/** The line under a combined finals table: how it is scored, and whether the order is provisional. */
export function finalsRoundsSummary(rounds: FinalsRounds): string {
  const counted = rounds.roundsCounted > 0 && rounds.roundsCounted < rounds.rounds
    ? `Best ${rounds.roundsCounted} of ${rounds.rounds} rounds count`
    : `All ${rounds.rounds} rounds count`;
  const provisional = rounds.complete ? '' : ' Provisional until every round has finished.';
  return `${counted}; lowest points wins.${provisional}`;
}
