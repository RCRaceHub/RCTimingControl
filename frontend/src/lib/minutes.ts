/**
 * Seconds as the text of a minutes box: whole minutes stay whole, others keep at most two decimals
 * (150 -> "2.5", 100 -> "1.67"). Times are stored in seconds; screens show and type minutes.
 */
export function secondsToMinutesText(seconds: number): string {
  return String(Number((seconds / 60).toFixed(2)));
}
