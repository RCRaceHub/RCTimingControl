import { useSyncExternalStore } from 'react';

/**
 * Whether a CSS media query matches now, following changes as the window is resized. False where the browser has no
 * {@code matchMedia} (such as the test environment), so a layout that needs the query starts in its narrow form.
 */
export function useMediaQuery(query: string): boolean {
  return useSyncExternalStore(
    notify => {
      const list = typeof window.matchMedia === 'function' ? window.matchMedia(query) : null;
      list?.addEventListener('change', notify);
      return () => list?.removeEventListener('change', notify);
    },
    () => (typeof window.matchMedia === 'function' ? window.matchMedia(query).matches : false),
    () => false,
  );
}
