import { useCallback, useSyncExternalStore } from 'react';
import { usePublicExperimentFlag } from './usePublicExperimentFlag';

const STORAGE_KEY = 'rctc.myName';
const listeners = new Set<() => void>();

function read(): string {
  try {
    return localStorage.getItem(STORAGE_KEY) ?? '';
  } catch {
    return '';
  }
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  window.addEventListener('storage', listener);
  return () => {
    listeners.delete(listener);
    window.removeEventListener('storage', listener);
  };
}

/** Lower case with spacing squeezed out, so "sam  Speed" finds "Sam Speed". */
export function nameKey(name: string): string {
  return name.replace(/\s+/g, '').toLowerCase();
}

/**
 * The spectator's own name (experimental switch findMyName), kept on this phone only and never sent anywhere.
 * {@code matches} says whether a driver's name is theirs, by the typed text being part of it; it is always false while
 * the switch is off or nothing is typed.
 */
export function useMyName() {
  const enabled = usePublicExperimentFlag('findMyName');
  const name = useSyncExternalStore(subscribe, read, () => '');
  const setName = useCallback((next: string) => {
    try {
      if (next.trim()) localStorage.setItem(STORAGE_KEY, next.trim());
      else localStorage.removeItem(STORAGE_KEY);
    } catch {
      // Private browsing: the name just is not kept
    }
    listeners.forEach(l => l());
  }, []);
  const key = nameKey(name);
  const matches = useCallback((driverName: string) => enabled && key.length >= 2 && nameKey(driverName).includes(key), [enabled, key]);
  return { enabled, name, setName, matches };
}
