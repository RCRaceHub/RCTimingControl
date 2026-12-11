// The driver's earpiece page (experimental switch driverVoice, #1007): pick your name once for the meeting, tap
// Start, and the phone speaks short calls for every heat and final you are in. Anonymous like the boards; the pick and
// the settings stay on this phone.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Settings } from 'lucide-react';

import { QueryError } from '@/components/QueryError';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Alert, AlertDescription } from '@/components/ui/alert';
import {
  speak, speechSupported, useDriverCues, useDriverVoiceDrivers, useTodaysMeeting, useWakeLock,
} from '@/hooks/useDriverVoice';
import { usePublicExperimentFlag, usePublicExperiments } from '@/hooks/usePublicExperimentFlag';
import {
  DEFAULT_SETTINGS, composeCue, loadDriver, loadSettings, saveDriver, saveSettings,
  type DriverVoiceSettings, type VoiceDetail,
} from '@/lib/driverVoice';
import { nameMatches } from '@/hooks/useMyName';

type CallKey = 'lap' | 'best' | 'ahead' | 'behind' | 'closing' | 'position' | 'flag' | 'penalty';

const CALLS: { key: CallKey; label: string }[] = [
  { key: 'lap', label: 'Lap time' },
  { key: 'best', label: 'Personal best / plus-minus' },
  { key: 'ahead', label: 'Gap to car ahead' },
  { key: 'behind', label: 'Gap to car behind' },
  { key: 'closing', label: 'Closing / being caught' },
  { key: 'position', label: 'Position changes' },
  { key: 'flag', label: 'The flag' },
  { key: 'penalty', label: 'Penalties on me' },
];

const DETAILS: { value: VoiceDetail; label: string }[] = [
  { value: 'lapsOnly', label: 'Lap times only' },
  { value: 'normal', label: 'Normal' },
  { value: 'full', label: 'Full' },
];

export default function ListenPage() {
  const experiments = usePublicExperiments();
  const enabled = usePublicExperimentFlag('driverVoice');
  const nowNext = useTodaysMeeting();
  const eventId = nowNext.data?.eventId ?? null;
  const drivers = useDriverVoiceDrivers(eventId);

  const [competitorId, setCompetitorId] = useState<number | null>(loadDriver);
  const [settings, setSettings] = useState<DriverVoiceSettings>(loadSettings);
  const [listening, setListening] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [search, setSearch] = useState('');
  const [recent, setRecent] = useState<string[]>([]);
  const [muted, setMuted] = useState(false);
  const settingsRef = useRef(settings);
  const mutedRef = useRef(muted);
  useEffect(() => {
    settingsRef.current = settings;
    mutedRef.current = muted;
  });

  const driver = useMemo(
    () => drivers.data?.find(d => d.competitorId === competitorId) ?? null,
    [drivers.data, competitorId],
  );
  const matches = useMemo(() => {
    const typed = search.trim().toLowerCase();
    return (drivers.data ?? []).filter(d => typed === '' || nameMatches(search, d.name) || d.name.toLowerCase().includes(typed));
  }, [drivers.data, search]);
  // A pick that is not in the meeting's list (the meeting changed) is not listening, so the picker shows again
  const active = listening && driver !== null;

  const onCue = (cue: Parameters<typeof composeCue>[0]) => {
    const text = composeCue(cue, settingsRef.current);
    if (!text) return;
    setRecent(list => [text, ...list].slice(0, 5));
    if (!mutedRef.current) speak(text, settingsRef.current.volume, settingsRef.current.voiceUri);
  };
  const status = useDriverCues(eventId, driver?.entryIds ?? [], active, onCue);
  const awake = useWakeLock(active);

  const update = (patch: Partial<DriverVoiceSettings>) => {
    const next = { ...settings, ...patch };
    setSettings(next);
    saveSettings(next);
  };
  const pick = (id: number | null) => {
    setCompetitorId(id);
    saveDriver(id);
    setListening(false);
  };

  if (experiments.isPending || nowNext.isPending) {
    return <p className="p-6 text-muted-foreground">Loading…</p>;
  }
  if (experiments.isError) {
    return <QueryError variant="page" message="Could not check whether driver voice is on." onRetry={experiments.refetch} />;
  }
  if (!enabled) {
    return (
      <div className="mx-auto max-w-md p-6">
        <h1 className="text-xl font-semibold">Driver voice</h1>
        <p className="mt-2 text-muted-foreground">Driver voice is not switched on at this club.</p>
      </div>
    );
  }
  if (nowNext.isError && !nowNext.data) {
    return <QueryError variant="page" message="Could not load the meeting." onRetry={nowNext.refetch} />;
  }
  if (eventId === null) {
    return (
      <div className="mx-auto max-w-md p-6">
        <h1 className="text-xl font-semibold">Driver voice</h1>
        <p className="mt-2 text-muted-foreground">There is no meeting running today.</p>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-md space-y-4 p-4">
      <header className="flex items-start justify-between">
        <div>
          <h1 className="text-xl font-semibold">Driver voice <span className="text-sm font-normal text-muted-foreground">(experimental)</span></h1>
          <p className="text-sm text-muted-foreground">{nowNext.data?.eventName ?? 'Today\'s meeting'}</p>
        </div>
        <Button variant="ghost" size="icon" aria-label="Settings" onClick={() => setShowSettings(s => !s)}>
          <Settings className="h-5 w-5" />
        </Button>
      </header>

      {!speechSupported() && (
        <Alert><AlertDescription className="text-destructive">This browser cannot speak. Try Chrome or Safari.</AlertDescription></Alert>
      )}

      {showSettings && (
        <section className="space-y-3 rounded-lg border p-3" aria-label="What do you want to hear?">
          <h2 className="font-medium">What do you want to hear?</h2>
          {CALLS.map(call => (
            <div key={call.key} className="flex items-center justify-between">
              <Label htmlFor={`call-${call.key}`}>{call.label}</Label>
              <Checkbox
                id={`call-${call.key}`}
                checked={settings[call.key]}
                onCheckedChange={v => update({ [call.key]: v === true })}
              />
            </div>
          ))}
          <div className="flex gap-2" role="radiogroup" aria-label="Detail">
            {DETAILS.map(d => (
              <Button
                key={d.value}
                type="button"
                role="radio"
                aria-checked={settings.detail === d.value}
                variant={settings.detail === d.value ? 'default' : 'outline'}
                size="sm"
                onClick={() => update({ detail: d.value })}
              >
                {d.label}
              </Button>
            ))}
          </div>
          <div className="flex items-center gap-2">
            <Label htmlFor="gap-under">Say gaps under</Label>
            <Input
              id="gap-under"
              type="number"
              min={0.5}
              step={0.5}
              className="w-20"
              value={settings.gapUnderS}
              onChange={e => update({ gapUnderS: Math.max(0.5, Number(e.target.value) || DEFAULT_SETTINGS.gapUnderS) })}
            />
            <span className="text-sm">s</span>
          </div>
          <div className="flex items-center gap-2">
            <Label htmlFor="volume">Volume</Label>
            <input
              id="volume"
              type="range"
              min={0.1}
              max={1}
              step={0.1}
              value={settings.volume}
              onChange={e => update({ volume: Number(e.target.value) })}
            />
          </div>
          <Button type="button" variant="outline" onClick={() => speak('Twelve point three. Test call.', settings.volume, settings.voiceUri)}>
            Test the voice
          </Button>
        </section>
      )}

      {drivers.isError && <QueryError message="Could not load the drivers." onRetry={drivers.refetch} />}

      {!active && (
        <section className="space-y-2">
          <p className="text-sm text-muted-foreground">Who are you? Pick once for the whole meeting.</p>
          <Input
            aria-label="Search name"
            placeholder="Search name"
            value={search}
            onChange={e => setSearch(e.target.value)}
          />
          <ul className="max-h-72 space-y-1 overflow-y-auto">
            {matches.map(d => (
              <li key={d.competitorId}>
                <Button
                  type="button"
                  variant={d.competitorId === competitorId ? 'default' : 'outline'}
                  className="w-full justify-start"
                  onClick={() => pick(d.competitorId)}
                >
                  {d.name}
                </Button>
              </li>
            ))}
            {drivers.data && matches.length === 0 && <li className="text-sm text-muted-foreground">No driver found.</li>}
          </ul>
          <Button
            type="button"
            className="w-full"
            disabled={driver === null}
            onClick={() => {
              setListening(true);
              // One call inside the tap unlocks speech on iPhones, which refuse it otherwise
              if (speechSupported()) window.speechSynthesis.speak(new SpeechSynthesisUtterance(''));
            }}
          >
            {driver ? `Start listening as ${driver.name}` : 'Pick your name to start'}
          </Button>
          <p className="text-xs text-muted-foreground">Tap once to switch the voice on, then keep the screen on. Your choice stays on this phone.</p>
        </section>
      )}

      {active && driver && (
        <section className="space-y-3">
          <p className="text-lg font-semibold">{driver.name}</p>
          <p className="text-sm text-muted-foreground">
            {status === 'connected' ? 'Voice on' : 'Connecting…'}
            {awake ? ' · screen kept awake' : ' · keep the screen on'}
          </p>
          <div aria-live="polite" className="min-h-16 rounded-lg border bg-muted p-3">
            {recent[0] ? `“${recent[0]}”` : 'Waiting for your next lap.'}
          </div>
          {recent.length > 1 && (
            <ul className="text-sm text-muted-foreground">
              {recent.slice(1).map((r, i) => <li key={`${i}-${r}`}>• {r}</li>)}
            </ul>
          )}
          <div className="grid grid-cols-2 gap-2">
            <Button type="button" variant="outline" onClick={() => setMuted(m => !m)}>{muted ? 'Unmute' : 'Mute'}</Button>
            <Button type="button" variant="outline" onClick={() => setListening(false)}>Stop</Button>
          </div>
        </section>
      )}
    </div>
  );
}
