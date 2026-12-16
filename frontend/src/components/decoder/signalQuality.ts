/** OpenStint's own words for a modulation error ratio: below 3 dB bad, 3 to 6 meh, 6 to 9 good, above 9 golden. */
export function merQuality(merDb: number): { label: string; tone: string } {
  if (merDb < 3) return { label: 'Bad', tone: 'text-destructive' };
  if (merDb < 6) return { label: 'Meh', tone: 'text-warning' };
  if (merDb < 9) return { label: 'Good', tone: 'text-success' };
  return { label: 'Golden', tone: 'text-success' };
}
