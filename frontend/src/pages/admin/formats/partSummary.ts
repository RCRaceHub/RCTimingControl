import type { RaceFormatConfig } from '@/lib/adminApi';
import type { FormatPart } from './FormatConfigFields';

/**
 * One line saying what a part of the format is set to, shown on its block. Every type has a qualifying and a finals
 * summary; only Points Finals has a class one (the others return an empty line, and have no Class block).
 */
export function partSummary(format: RaceFormatConfig, part: FormatPart): string {
  if (part === 'class' && format.type !== 'POINTS_FINALS') return '';
  const minutes = (n: number) => `${n} min`;
  const count = (n: number, noun: string) => `${n} ${noun}${n === 1 ? '' : 's'}`;
  switch (format.type) {
    case 'TIMED':
      return part === 'qualifying' ? `${minutes(format.durationMinutes)} · ${format.startType.toLowerCase()}` : 'Same race as qualifying';
    case 'BUMP_UP':
      return part === 'qualifying'
        ? `${count(format.qualifyingHeats, 'heat')} · ${minutes(format.heatDurationMinutes)} · best ${format.bestHeatsCount}`
        : `${count(format.finalsRounds ?? 1, 'round')} · grid ${format.gridSize} · bump ${format.bumpSpots}`;
    case 'POINTS_FINALS':
      if (part === 'qualifying') return `${count(format.qualifyingHeats, 'heat')} · ${minutes(format.heatDurationMinutes)}`;
      if (part === 'finals') return `${count(format.finalsCount, 'final')} · ${minutes(format.finalDurationMinutes)}`;
      return format.scoringSystemId == null ? 'Scoring set by hand' : 'Follows a scoring system';
    case 'SHIKABANE':
      return part === 'qualifying'
        ? (format.heatLaps > 0 ? `${format.heatLaps} lap heats` : `${minutes(format.heatDurationMinutes)} heats`)
        : (format.mains > 0 ? `${format.mains} mains · promote ${format.promotionSpots}` : 'No mains');
  }
}
