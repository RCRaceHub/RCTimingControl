import type { RaceFormatConfig } from '@/lib/adminApi';
import type { FormatPart } from './FormatConfigFields';

/** One line saying what a part of the format is set to, shown on its block. */
export function partSummary(format: RaceFormatConfig, part: FormatPart): string {
  const minutes = (n: number) => `${n} min`;
  switch (format.type) {
    case 'TIMED':
      return part === 'qualifying' ? `${minutes(format.durationMinutes)} · ${format.startType.toLowerCase()}` : 'Same race as qualifying';
    case 'BUMP_UP':
      return part === 'qualifying'
        ? `${format.qualifyingHeats} heats · ${minutes(format.heatDurationMinutes)} · best ${format.bestHeatsCount}`
        : `${format.finalsRounds ?? 1} rounds · grid ${format.gridSize} · bump ${format.bumpSpots}`;
    case 'POINTS_FINALS':
      if (part === 'qualifying') return `${format.qualifyingHeats} heats · ${minutes(format.heatDurationMinutes)}`;
      if (part === 'finals') return `${format.finalsCount} finals · ${minutes(format.finalDurationMinutes)}`;
      return format.scoringSystemId == null ? 'Scoring set by hand' : 'Follows a scoring system';
    case 'SHIKABANE':
      return part === 'qualifying'
        ? (format.heatLaps > 0 ? `${format.heatLaps} lap heats` : `${minutes(format.heatDurationMinutes)} heats`)
        : (format.mains > 0 ? `${format.mains} mains · promote ${format.promotionSpots}` : 'No mains');
  }
}
