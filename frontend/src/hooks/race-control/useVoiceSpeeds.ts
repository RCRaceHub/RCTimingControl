import { useEffect } from 'react';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { voiceOf, type AudioSettingsDto } from '@/lib/audioApi';
import { setVoiceSpeeds } from '@/lib/audioOutput';

/**
 * Gives this tab the club's per-call speeds while the {@code voiceGrid} experiment is on, so every spoken call and
 * pre-made clip it plays runs at its call's speed times the master speed. With the switch off the speeds are cleared.
 * The name styles are applied by the server when it words a call, so nothing is needed for them here.
 */
export function useVoiceSpeeds(settings: AudioSettingsDto | null | undefined) {
  const on = useExperimentFlag('voiceGrid');
  const voice = voiceOf(settings);
  const key = JSON.stringify([voice.masterSpeed, voice.speeds]);
  useEffect(() => {
    setVoiceSpeeds(on ? { master: voice.masterSpeed, speeds: voice.speeds } : null);
    return () => setVoiceSpeeds(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [on, key]);
}
