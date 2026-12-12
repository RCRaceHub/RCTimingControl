import { useState } from 'react';
import { toast } from 'sonner';
import { ChevronDown, ChevronUp, Volume2, VolumeX, Loader2 } from 'lucide-react';
import { Switch } from '@/components/ui/switch';
import { Slider } from '@/components/ui/slider';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { SoundCardPicker } from '@/components/audio/SoundCardPicker';
import { LOCAL_OUTPUT_ID } from '@/lib/audioRouting';
import { AudioDetailFields } from '@/components/audio/AudioDetailFields';
import { AudioTemplatesBar } from '@/components/audio/AudioTemplatesBar';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';
import { useAudioVolume } from '@/hooks/race-control/useAudioVolume';
import { playCueHere, playPreview, silenceSpeech, speakPreview } from '@/lib/audioOutput';
import {
  ANNOUNCEMENT_TOGGLES,
  getAudioSettings,
  getPiperTestClip,
  patchAudioSettings,
  type AudioSettingsDto,
} from '@/lib/audioApi';
import type { RecentCall } from '@/hooks/race-control/useAnnouncements';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';

interface Props {
  /** The calls just played on this page, newest first. */
  recentCalls?: RecentCall[];
}

export function AudioSettingsPanel({ recentCalls = [] }: Props) {
  const [isOpen, setIsOpen] = useState(false);
  const [volume, setVolume] = useAudioVolume();
  const queryClient = useQueryClient();
  const voiceGrid = useExperimentFlag('voiceGrid');

  const { data: settings, isLoading } = useQuery({
    queryKey: raceControlQueryKeys.audioSettings(),
    queryFn: () => getAudioSettings(),
  });

  const mutation = useMutation({
    mutationFn: (s: AudioSettingsDto) => patchAudioSettings(s),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.audioSettings() }),
  });

  // Test audio: speak a sample sentence through the browser voice (AUDIO-11)
  const testAudio = () => speakPreview(
    'Testing audio. Race control online. First place, Car 12. Second place, Car 7.',
    volume / 100,
  );

  // Test Piper: play a clip from the club's Piper voice, or say it can't be reached
  const [piperTesting, setPiperTesting] = useState(false);
  const testPiper = async () => {
    setPiperTesting(true);
    let url: string | null = null;
    try {
      url = URL.createObjectURL(await getPiperTestClip());
      const audio = new Audio(url);
      const clip = url;
      audio.onended = () => URL.revokeObjectURL(clip);
      await new Promise<void>((resolve, reject) => {
        audio.addEventListener('play', () => resolve());
        playPreview(audio, volume / 100, reject);
      });
    } catch {
      if (url) URL.revokeObjectURL(url);
      toast.error('Piper could not be reached or its clip would not play, so spoken calls will use the browser voice.');
    } finally {
      setPiperTesting(false);
    }
  };

  const toggleSetting = (key: keyof AudioSettingsDto) => {
    if (!settings) return;
    const updated = { ...settings, [key]: settings[key] === false };
    mutation.mutate(updated);
  };

  const updateRunningOrder = (
    change: Partial<Pick<AudioSettingsDto, 'runningOrderPercent' | 'runningOrderAllUpTo'>>,
  ) => {
    if (!settings) return;
    mutation.mutate({ ...settings, ...change });
  };

  const updateStartCountdown = (seconds: number) => {
    if (!settings) return;
    mutation.mutate({ ...settings, startCountdownSeconds: seconds });
  };

  const updateTimeUpText = (text: string) => {
    if (!settings || text === settings.timeUpText) return;
    mutation.mutate({ ...settings, timeUpText: text });
  };

  const allEnabled =
    settings !== undefined &&
    ANNOUNCEMENT_TOGGLES.every(({ key }) => settings[key] !== false);
  const someEnabled =
    settings !== undefined &&
    ANNOUNCEMENT_TOGGLES.some(({ key }) => settings[key] !== false);

  const statusDot = allEnabled
    ? 'bg-[var(--flag-green)]'
    : someEnabled
      ? 'bg-[var(--flag-yellow)]'
      : 'bg-[var(--flag-red)]';

  return (
    <div className="border-b" data-testid="audio-settings-panel">
      <button
        onClick={() => setIsOpen(!isOpen)}
        className="flex h-10 w-full items-center gap-2 px-4 hover:bg-muted/50 select-none"
        aria-expanded={isOpen}
        aria-controls="audio-settings-panel-content"
      >
        <Volume2 className="h-4 w-4 shrink-0" aria-hidden="true" />
        <span className="text-sm font-normal">Audio Settings</span>
        <span
          className={`ml-auto h-2 w-2 rounded-full ${statusDot}`}
          aria-label="Audio status"
          data-testid="audio-status-dot"
        />
        {isOpen ? (
          <ChevronUp className="h-4 w-4" aria-hidden="true" />
        ) : (
          <ChevronDown className="h-4 w-4" aria-hidden="true" />
        )}
      </button>

      {isOpen && (
        <div
          id="audio-settings-panel-content"
          className="px-4 pb-4 space-y-4"
        >
          <section aria-label="Recent calls" data-testid="recent-calls">
            <div className="flex items-center justify-between">
              <p className="text-xs font-semibold text-muted-foreground">Recent calls</p>
              <Button size="sm" variant="outline" onClick={() => silenceSpeech()}
                      title="Stop what is being said and drop every call waiting">
                Silence
              </Button>
            </div>
            {recentCalls.length === 0 ? (
              <p className="text-sm text-muted-foreground">Nothing announced yet for this race.</p>
            ) : (
              <ul className="max-h-40 space-y-1 overflow-y-auto pt-1 text-sm">
                {recentCalls.map((call) => (
                  <li key={call.id} className="flex gap-2">
                    <time className="shrink-0 tabular-nums text-muted-foreground" dateTime={new Date(call.at).toISOString()}>
                      {new Date(call.at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
                    </time>
                    <span>{call.text}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>
          {isLoading ? (
            <div className="flex items-center gap-2 py-4">
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              <span className="text-sm text-muted-foreground">
                Loading settings…
              </span>
            </div>
          ) : settings ? (
            <>
              <AudioTemplatesBar />

              <p className="text-xs font-semibold text-muted-foreground pt-2">
                Announcement Types
              </p>

              {ANNOUNCEMENT_TOGGLES.map(({ key, label }) => (
                <div key={key} className="flex items-center justify-between h-10">
                  <label className="text-sm" htmlFor={`toggle-${key}`}>
                    {label}
                  </label>
                  <Switch
                    id={`toggle-${key}`}
                    checked={settings[key] !== false}
                    onCheckedChange={() => toggleSetting(key)}
                    aria-label={label}
                  />
                </div>
              ))}

              <div className="flex items-center gap-2">
                <label className="text-sm shrink-0" htmlFor="running-order-percent">
                  Running order names the top
                </label>
                <Input
                  id="running-order-percent"
                  type="number"
                  min={1}
                  max={100}
                  defaultValue={settings.runningOrderPercent}
                  onBlur={(e) =>
                    updateRunningOrder({
                      runningOrderPercent: Math.min(100, Math.max(1, parseInt(e.target.value, 10) || 50)),
                    })
                  }
                  className="w-20 h-8 text-center"
                />
                <span className="text-sm text-muted-foreground">% of drivers</span>
              </div>

              <div className="flex items-center gap-2">
                <label className="text-sm shrink-0" htmlFor="running-order-all-up-to">
                  ...but all of them when there are
                </label>
                <Input
                  id="running-order-all-up-to"
                  type="number"
                  min={0}
                  max={100}
                  defaultValue={settings.runningOrderAllUpTo}
                  onBlur={(e) => {
                    const n = parseInt(e.target.value, 10);
                    updateRunningOrder({ runningOrderAllUpTo: Math.min(100, Math.max(0, Number.isNaN(n) ? 5 : n)) });
                  }}
                  className="w-20 h-8 text-center"
                />
                <span className="text-sm text-muted-foreground">or fewer</span>
              </div>

              <div className="flex items-center gap-2">
                <label className="text-sm shrink-0" htmlFor="start-countdown">
                  Start lead-in
                </label>
                <Input
                  id="start-countdown"
                  type="number"
                  min={0}
                  max={60}
                  defaultValue={settings.startCountdownSeconds ?? 10}
                  onBlur={(e) => updateStartCountdown(Math.min(60, Math.max(0, parseInt(e.target.value, 10) || 0)))}
                  className="w-20 h-8 text-center"
                />
                <span className="text-sm text-muted-foreground">seconds (0 for none)</span>
              </div>

              <div className="space-y-1">
                <label className="text-sm" htmlFor="time-up-text">
                  When the race time is up, say
                </label>
                <Input
                  id="time-up-text"
                  key={settings.timeUpText}
                  maxLength={200}
                  defaultValue={settings.timeUpText ?? ''}
                  onBlur={(e) => updateTimeUpText(e.target.value)}
                  className="h-8"
                />
                <p className="text-xs text-muted-foreground">Leave empty for the standard wording.</p>
              </div>

              <details className="rounded-md border px-3 py-2">
                <summary className="cursor-pointer text-sm font-medium select-none">Spoken wording and countdown</summary>
                <AudioDetailFields
                  settings={settings}
                  onChange={(next) => mutation.mutate(next)}
                  idPrefix="rc"
                  section="wording"
                  voiceGrid={voiceGrid}
                />
              </details>
              <details className="rounded-md border px-3 py-2">
                <summary className="cursor-pointer text-sm font-medium select-none">Timings and tones</summary>
                <AudioDetailFields
                  settings={settings}
                  onChange={(next) => mutation.mutate(next)}
                  idPrefix="rc"
                  section="timings"
                />
              </details>

              <p className="text-xs font-semibold text-muted-foreground pt-2">
                Volume
              </p>
              <div className="flex items-center gap-2">
                <Slider
                  value={[volume]}
                  onValueChange={([v]) => setVolume(v)}
                  min={0}
                  max={100}
                  step={5}
                  className="flex-1"
                  aria-label="Audio volume"
                />
                {volume > 0 ? (
                  <Volume2 className="h-4 w-4 shrink-0" aria-hidden="true" />
                ) : (
                  <VolumeX className="h-4 w-4 shrink-0" aria-hidden="true" />
                )}
                <span className="text-xs w-8 text-right">{volume}%</span>
              </div>

              <div className="flex flex-wrap gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={testAudio}
                  aria-label="Test audio"
                >
                  ▶ Test Audio
                </Button>
                <Button variant="outline" size="sm" onClick={() => playCueHere({ kind: 'horn', horn: 'start', sounds: settings.hornSounds }, volume / 100)}>
                  ▶ Start horn
                </Button>
                <Button variant="outline" size="sm" onClick={() => playCueHere({ kind: 'horn', horn: 'finish', sounds: settings.hornSounds }, volume / 100)}>
                  ▶ Finish horn
                </Button>
                <Button variant="outline" size="sm" onClick={() => playCueHere({ kind: 'horn', horn: 'tick', sounds: settings.hornSounds }, volume / 100)}>
                  ▶ Tick
                </Button>
                {([['faster', 'Faster lap'], ['onPace', 'On-pace lap'], ['slower', 'Slower lap']] as const).map(
                  ([pace, label]) => (
                    <Button key={pace} variant="outline" size="sm" onClick={() => playCueHere({
                      kind: 'lapBeep', pace, sounds: settings.hornSounds,
                      tone: { hz: settings.tuning?.lapBeepHz, ms: settings.tuning?.lapBeepMs },
                    }, volume / 100)}>
                      ▶ {label}
                    </Button>
                  ))}
                <Button variant="outline" size="sm" onClick={testPiper} disabled={piperTesting}>
                  {piperTesting ? 'Asking Piper…' : '▶ Piper voice'}
                </Button>
              </div>
              <div className="space-y-1">
                <p className="text-xs font-semibold text-muted-foreground">Sound card</p>
                <SoundCardPicker outputId={LOCAL_OUTPUT_ID} />
              </div>
              <p className="text-xs text-muted-foreground">
                Plays a sample announcement and each sound to verify speakers are working. They play on the
                sound card chosen above for Race control, in this browser, which is where the race is announced.
              </p>
            </>
          ) : null}
        </div>
      )}
    </div>
  );
}
