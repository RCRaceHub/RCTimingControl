import type { ScrutineerDriver } from '@/lib/scrutineeringApi';

/**
 * Whether a driver matches what the scrutineer typed: part of the name, the car number, or a transponder number
 * (the transponder search supports the transponder check). An empty search matches everyone.
 */
export function matchesSearch(driver: ScrutineerDriver, search: string): boolean {
  const q = search.trim().toLowerCase();
  if (!q) return true;
  return (
    driver.name.toLowerCase().includes(q) ||
    (driver.carNumber ?? '').toLowerCase() === q ||
    driver.transponders.some(t => t.toLowerCase().includes(q))
  );
}
