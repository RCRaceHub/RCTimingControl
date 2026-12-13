import { useCallback, useSyncExternalStore } from 'react';

const STORAGE_KEY = 'rctc.myName';
const listeners = new Set<() => void>();
// Kept when the browser will not store it (private browsing), so the box still works for this visit
let memory = '';

function read(): string {
  try {
    return localStorage.getItem(STORAGE_KEY) ?? memory;
  } catch {
    return memory;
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

/** Lower case, accents removed and spacing squeezed to single spaces, so "zoe" finds "Zoë  Smith". */
export function nameWords(name: string): string[] {
  return name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().split(/\s+/).filter(Boolean);
}

/**
 * Whether every word typed starts some word of the driver's name, so "sam sp" finds "Sam Speed" but "li" does not
 * find "Alice" or "Phil". Nothing typed, or one letter, matches nothing.
 */
export function nameMatches(typed: string, driverName: string): boolean {
  const wanted = nameWords(typed);
  if (wanted.join('').length < 2) return false;
  const words = nameWords(driverName);
  return wanted.every(w => words.some(d => d.startsWith(w)));
}

/**
 * The spectator's own name kept on this phone only and never sent anywhere. The text
 * is stored as typed, so a space can be typed; it is trimmed only when matching. {@code matches} says whether a
 * driver's name is theirs.
 */
export function useMyName() {
  const name = useSyncExternalStore(subscribe, read, () => '');
  const setName = useCallback((next: string) => {
    memory = next;
    try {
      if (next) localStorage.setItem(STORAGE_KEY, next);
      else localStorage.removeItem(STORAGE_KEY);
    } catch {
      // Private browsing: the name just is not kept beyond this visit
    }
    // Same-tab changes do not raise a storage event, so tell the subscribers ourselves
    listeners.forEach(l => l());
  }, []);
  const matches = useCallback((driverName: string) => nameMatches(name, driverName), [name]);
  return { name, setName, matches };
}
