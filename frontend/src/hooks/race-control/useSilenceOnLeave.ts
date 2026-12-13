import { useEffect } from 'react';
import { silenceSpeech } from '@/lib/audioOutput';

/**
 * Drops the announcer queue and stops any speech in progress when the page that plays the club's calls is left,
 * so calls that were still waiting do not carry on over the next screen.
 */
export function useSilenceOnLeave() {
  useEffect(() => () => silenceSpeech(false), []);
}
