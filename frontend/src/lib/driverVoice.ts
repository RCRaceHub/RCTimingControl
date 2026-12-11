// The driver voice experiment (#1007): what a driver's phone does with the cues the server sends. The server decides
// what is worth saying and words it; this only drops the parts the driver switched off, joins the rest and keeps the
// driver's choices on the phone.

/** One part of a cue, as the server sends it on `/topic/event/{id}/driver-cues`. */
export type DriverCueSegment = {
  kind: 'lap' | 'best' | 'position' | 'ahead' | 'behind' | 'penalty' | 'flag';
  text: string;
  gapMs: number | null;
  closing: boolean;
};

/** A spoken message for one car. */
export type DriverCue = {
  type: 'driverCue';
  id: string;
  at: number;
  entryId: number;
  kind: 'lap' | 'penalty' | 'flag';
  segments: DriverCueSegment[];
};

/** How much a driver wants to hear: lap times only, the usual calls, or everything including "plus" times. */
export type VoiceDetail = 'lapsOnly' | 'normal' | 'full';

/** The driver's choices, kept on this phone. */
export type DriverVoiceSettings = {
  lap: boolean;
  best: boolean;
  ahead: boolean;
  behind: boolean;
  closing: boolean;
  position: boolean;
  flag: boolean;
  penalty: boolean;
  detail: VoiceDetail;
  /** Gaps longer than this many seconds are left out. */
  gapUnderS: number;
  /** 0 to 1. */
  volume: number;
  /** The chosen speech voice's URI, or '' for the phone's default. */
  voiceUri: string;
};

export const DEFAULT_SETTINGS: DriverVoiceSettings = {
  lap: true,
  best: true,
  ahead: true,
  behind: true,
  closing: true,
  position: true,
  flag: true,
  penalty: false,
  detail: 'normal',
  gapUnderS: 3,
  volume: 1,
  voiceUri: '',
};

const SETTINGS_KEY = 'rctc.driverVoice.settings';
const DRIVER_KEY = 'rctc.driverVoice.driver';

/** The words to say for a cue under the driver's settings, or null when nothing is left to say. */
export function composeCue(cue: DriverCue, settings: DriverVoiceSettings): string | null {
  const parts: string[] = [];
  for (const segment of cue.segments) {
    if (!settings[segment.kind]) continue;
    if (settings.detail === 'lapsOnly' && !['lap', 'penalty', 'flag'].includes(segment.kind)) continue;
    if (segment.kind === 'best' && settings.detail === 'normal' && segment.text.startsWith('plus')) continue;
    if ((segment.kind === 'ahead' || segment.kind === 'behind') && segment.gapMs !== null
      && segment.gapMs > settings.gapUnderS * 1000) continue;
    let text = segment.text;
    if (!settings.closing) text = text.replace(/, (closing|pulling away)$/, '');
    parts.push(text);
  }
  return parts.length > 0 ? parts.join('. ') : null;
}

/** The saved settings, with the defaults for anything missing or unreadable. */
export function loadSettings(): DriverVoiceSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    return raw ? { ...DEFAULT_SETTINGS, ...(JSON.parse(raw) as Partial<DriverVoiceSettings>) } : DEFAULT_SETTINGS;
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function saveSettings(settings: DriverVoiceSettings): void {
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Private browsing: the choices last for this visit only
  }
}

/** The competitor this phone follows, or null. */
export function loadDriver(): number | null {
  try {
    const raw = localStorage.getItem(DRIVER_KEY);
    const id = raw ? Number(raw) : NaN;
    return Number.isFinite(id) ? id : null;
  } catch {
    return null;
  }
}

export function saveDriver(competitorId: number | null): void {
  try {
    if (competitorId === null) localStorage.removeItem(DRIVER_KEY);
    else localStorage.setItem(DRIVER_KEY, String(competitorId));
  } catch {
    // Private browsing: the pick lasts for this visit only
  }
}
