import { useEffect } from 'react';
import { voiceOf, type AudioSettingsDto } from '@/lib/audioApi';
import { setVoiceSpeeds } from '@/lib/audioOutput';

/**
 * Gives this tab the club's per-call speeds, so every spoken call and pre-made clip it plays runs at its call's
 * speed times the master speed.
 * The name styles are applied by the server when it words a call, so nothing is needed for them here.
 */
export function useVoiceSpeeds(settings: AudioSettingsDto | null | undefined) {
  const voice = voiceOf(settings);
  const key = JSON.stringify([voice.masterSpeed, voice.speeds]);
  useEffect(() => {
    setVoiceSpeeds({ master: voice.masterSpeed, speeds: voice.speeds });
    return () => setVoiceSpeeds(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
}
