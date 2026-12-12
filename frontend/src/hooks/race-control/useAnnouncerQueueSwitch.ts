import { useEffect } from 'react';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { setAnnouncerQueueEnabled, silenceSpeech } from '@/lib/audioOutput';

/**
 * Turns this tab's announcer queue on or off with the {@code announcerQueue} experiment switch. Used by every page
 * that plays race sounds (race control, an audio output page, open practice), all of which are for signed-in
 * officials, who can read the switch.
 */
export function useAnnouncerQueueSwitch() {
  const on = useExperimentFlag('announcerQueue');
  useEffect(() => {
    setAnnouncerQueueEnabled(on);
    return () => {
      silenceSpeech(false);
      setAnnouncerQueueEnabled(false);
    };
  }, [on]);
}
