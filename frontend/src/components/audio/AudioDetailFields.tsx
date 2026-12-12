import { toast } from 'sonner';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { SOUND_ROUTES } from '@/lib/audioRouting';
import { SPEECH_RATES } from '@/lib/practiceSpeech';
import {
  DEFAULT_WORDING,
  tuningOf,
  voiceOf,
  type NameStyle,
  type AudioSettingsDto,
  type AudioTuning,
  type AudioWording,
} from '@/lib/audioApi';

/** The spoken lines in the order they happen in a race, with what the club can put in each. */
const WORDING_FIELDS: { key: keyof AudioWording; label: string; fills?: string }[] = [
  { key: 'startLeadIn', label: 'Start lead-in call', fills: '{seconds}' },
  { key: 'gridCall', label: 'Grid call', fills: '{race} {drivers}' },
  { key: 'go', label: 'Race started' },
  { key: 'stop', label: 'Race stopped' },
  { key: 'resume', label: 'Race resumed' },
  { key: 'abandon', label: 'Race abandoned' },
  { key: 'raceFinished', label: 'Race finished' },
  { key: 'nextRace', label: 'Next race after a finish', fills: '{race}' },
  { key: 'marshals', label: 'Marshals after a finish', fills: '{marshals}' },
  { key: 'runningOrder', label: 'Running order call', fills: '{positions}' },
  { key: 'carFinish', label: 'Each car as it finishes', fills: '{car} {name}' },
];

type NumericTuningKey = Exclude<keyof AudioTuning, 'firstNamesOnly' | 'voice'>;

const TUNING_FIELDS: { key: NumericTuningKey; label: string; unit: string; min: number; max: number }[] = [
  { key: 'runningOrderEarlyPeriodMinutes', label: 'Running order: early period', unit: 'minutes', min: 0, max: 120 },
  { key: 'runningOrderEarlyEveryMinutes', label: 'Called every, early on', unit: 'minutes', min: 1, max: 60 },
  { key: 'runningOrderLaterEveryMinutes', label: 'Called every, after it', unit: 'minutes', min: 1, max: 60 },
  { key: 'finalSeconds', label: 'Final seconds counted', unit: 'seconds (0 for none)', min: 0, max: 10 },
  { key: 'lapBeepHz', label: 'Lap beep pitch', unit: 'Hz', min: 100, max: 2000 },
  { key: 'lapBeepMs', label: 'Lap beep length', unit: 'milliseconds', min: 50, max: 1000 },
];

/** The calls with a speed, in the grid's order (the lap beeps and horns are not spoken). */
const SPOKEN_ROUTES = SOUND_ROUTES.filter((r) => !['startHorn', 'finishHorn', 'tick', 'lapBeep', 'practiceLaps'].includes(r.id));

/** The name styles a call can use; a call missing here never says a driver's name. */
const NAME_CHOICES: Record<string, { value: NameStyle; label: string }[]> = {
  stagger: [
    { value: 'FULL', label: 'Full name' },
    { value: 'FIRST', label: 'First name' },
    { value: 'NUMBER', label: 'Car number only' },
  ],
  carFinish: [
    { value: 'FULL', label: 'Full name' },
    { value: 'FIRST', label: 'First name' },
    { value: 'NUMBER', label: 'Car number only' },
  ],
  nextRace: [
    { value: 'FULL', label: 'Full name' },
    { value: 'FIRST', label: 'First name' },
  ],
  runningOrder: [
    { value: 'FULL', label: 'Full name' },
    { value: 'FIRST', label: 'First name' },
  ],
};

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));

/** The countdown call times written as seconds, such as "600, 300, 120, 60, 30". */
function parseIntervals(text: string): number[] | null {
  const parts = text.split(/[\s,]+/).filter(Boolean);
  const seconds = parts.map(Number);
  if (parts.length === 0 || parts.length > 10) return null;
  return seconds.every((n) => Number.isInteger(n) && n >= 1 && n <= 3600) ? seconds : null;
}

interface AudioDetailFieldsProps {
  settings: AudioSettingsDto;
  /** Called with the settings as changed; race control saves them at once, the admin page on Save. */
  onChange: (next: AudioSettingsDto) => void;
  /** Keeps element ids apart where more than one of these is on a page. */
  idPrefix: string;
  /**
   * Which group of fields to show: the spoken wording with the countdown calls and names, the timings and tones, or
   * both one after the other (race control's panel). The admin page puts each group on its own tab.
   */
  section?: 'wording' | 'timings' | 'all';
  /** Shows the voice grid (speed and name style per call) in place of the single first-names switch (experiment voiceGrid). */
  voiceGrid?: boolean;
}

/**
 * The wording of each spoken line, the countdown call times and the other timings and tones (#299). Each box
 * saves when it loses focus; an empty wording box goes back to the standard wording.
 */
export function AudioDetailFields({ settings, onChange, idPrefix, section = 'all', voiceGrid = false }: AudioDetailFieldsProps) {
  const wording = { ...DEFAULT_WORDING, ...settings.wording };
  const tuning = tuningOf(settings);
  const intervals = settings.countdownIntervals ?? [600, 300, 120, 60, 30];

  const showWording = section !== 'timings';
  const showTimings = section !== 'wording';

  return (
    <div className="space-y-4">
      {showWording && (
        <>
          <p className="text-xs font-semibold text-muted-foreground pt-2">Spoken wording</p>
          <p className="text-xs text-muted-foreground">
            Leave a box empty for the standard wording. The words in braces are filled in as the line is spoken.
          </p>
          {WORDING_FIELDS.map(({ key, label, fills }) => (
            <div key={key} className="space-y-1">
              <Label htmlFor={`${idPrefix}-wording-${key}`}>{label}</Label>
              <Input
                id={`${idPrefix}-wording-${key}`}
                key={wording[key]}
                maxLength={200}
                defaultValue={wording[key]}
                placeholder={DEFAULT_WORDING[key]}
                onBlur={(e) => {
                  if (e.target.value === wording[key]) return;
                  onChange({ ...settings, wording: { ...wording, [key]: e.target.value } });
                }}
                className="h-8"
              />
              {fills && <p className="text-xs text-muted-foreground">Fills in: {fills}</p>}
            </div>
          ))}

          <p className="text-xs font-semibold text-muted-foreground pt-2">Countdown calls</p>
          <div className="space-y-1">
            <Label htmlFor={`${idPrefix}-intervals`}>Seconds before the end of a timed race</Label>
            <Input
              id={`${idPrefix}-intervals`}
              key={intervals.join(',')}
              defaultValue={intervals.join(', ')}
              onBlur={(e) => {
                const parsed = parseIntervals(e.target.value);
                if (!parsed) {
                  toast.error('Give up to 10 times, each from 1 to 3600 seconds, such as 600, 300, 120, 60, 30.');
                  e.target.value = intervals.join(', ');
                  return;
                }
                if (parsed.join(',') === intervals.join(',')) return;
                onChange({ ...settings, countdownIntervals: parsed });
              }}
              className="h-8"
            />
            <p className="text-xs text-muted-foreground">Seconds, separated by commas (600 is 10 minutes).</p>
          </div>

          {voiceGrid && <VoiceFields settings={settings} onChange={onChange} idPrefix={idPrefix} />}

          <p className="text-xs font-semibold text-muted-foreground pt-2">Names</p>
          <div className="flex items-center gap-2">
            <Switch
              id={`${idPrefix}-first-names`}
              checked={tuning.firstNamesOnly}
              onCheckedChange={(checked) => onChange({ ...settings, tuning: { ...tuning, firstNamesOnly: checked } })}
            />
            <Label htmlFor={`${idPrefix}-first-names`}>{voiceGrid ? 'Say first names only at a stagger start (used when its name style below is not set)' : 'Say first names only when calling drivers to start'}</Label>
          </div>
        </>
      )}

      {showTimings && (
        <>
          <p className="text-xs font-semibold text-muted-foreground pt-2">Timings and tones</p>
          {TUNING_FIELDS.map(({ key, label, unit, min, max }) => (
            <div key={key} className="flex flex-wrap items-center gap-2">
              <Label htmlFor={`${idPrefix}-tuning-${key}`} className="shrink-0">{label}</Label>
              <Input
                id={`${idPrefix}-tuning-${key}`}
                key={tuning[key]}
                type="number"
                min={min}
                max={max}
                defaultValue={tuning[key]}
                onBlur={(e) => {
                  const typed = parseInt(e.target.value, 10);
                  const value = Number.isNaN(typed) ? tuning[key] : clamp(typed, min, max);
                  if (value === tuning[key]) {
                    e.target.value = String(value);
                    return;
                  }
                  onChange({ ...settings, tuning: { ...tuning, [key]: value } });
                }}
                className="w-24 h-8 text-center"
              />
              <span className="text-sm text-muted-foreground">{unit}</span>
            </div>
          ))}
        </>
      )}
    </div>
  );
}

interface VoiceFieldsProps {
  settings: AudioSettingsDto;
  onChange: (next: AudioSettingsDto) => void;
  idPrefix: string;
}

/**
 * The voice grid (experiment voiceGrid): a master speed, then a speed and a name style for each spoken call. "Normal"
 * leaves a call as it was. Speeds are 1.0 to 2.0 in steps of 0.1 and multiply with the master.
 */
function VoiceFields({ settings, onChange, idPrefix }: VoiceFieldsProps) {
  const tuning = tuningOf(settings);
  const voice = voiceOf(settings);
  const save = (next: typeof voice) => onChange({ ...settings, tuning: { ...tuning, voice: next } });

  const setSpeed = (route: string, value: string) => {
    const speeds = { ...voice.speeds };
    if (value === '') delete speeds[route];
    else speeds[route] = Number(value);
    save({ ...voice, speeds });
  };
  const setName = (route: string, value: string) => {
    const names = { ...voice.names };
    if (value === '') delete names[route];
    else names[route] = value as NameStyle;
    save({ ...voice, names });
  };

  return (
    <div className="space-y-2">
      <p className="text-xs font-semibold text-muted-foreground pt-2">Voice speed and names</p>
      <div className="flex items-center gap-2">
        <Label htmlFor={`${idPrefix}-voice-master`} className="shrink-0">All announcements</Label>
        <select
          id={`${idPrefix}-voice-master`}
          value={String(voice.masterSpeed)}
          onChange={(e) => save({ ...voice, masterSpeed: Number(e.target.value) })}
          className="h-8 rounded-md border bg-background px-2 text-sm"
        >
          {SPEECH_RATES.map((r) => (
            <option key={r} value={r}>{r === 1 ? 'Normal (1.0)' : r.toFixed(1)}</option>
          ))}
        </select>
      </div>
      <table className="w-full text-sm">
        <thead>
          <tr className="text-left text-xs text-muted-foreground">
            <th className="font-medium py-1">Call</th>
            <th className="font-medium py-1">Speed</th>
            <th className="font-medium py-1">Names</th>
          </tr>
        </thead>
        <tbody>
          {SPOKEN_ROUTES.map(({ id, label }) => {
            const choices = NAME_CHOICES[id];
            return (
              <tr key={id} className="border-t">
                <td className="py-1 pr-2">{label}</td>
                <td className="py-1 pr-2">
                  <select
                    aria-label={`Speed: ${label}`}
                    value={voice.speeds[id] === undefined ? '' : String(voice.speeds[id])}
                    onChange={(e) => setSpeed(id, e.target.value)}
                    className="h-8 rounded-md border bg-background px-1 text-sm"
                  >
                    <option value="">Normal</option>
                    {SPEECH_RATES.filter((r) => r !== 1).map((r) => (
                      <option key={r} value={r}>{r.toFixed(1)}</option>
                    ))}
                  </select>
                </td>
                <td className="py-1">
                  {choices ? (
                    <select
                      aria-label={`Names: ${label}`}
                      value={voice.names[id] ?? ''}
                      onChange={(e) => setName(id, e.target.value)}
                      className="h-8 rounded-md border bg-background px-1 text-sm"
                    >
                      <option value="">As before</option>
                      {choices.map((c) => (
                        <option key={c.value} value={c.value}>{c.label}</option>
                      ))}
                    </select>
                  ) : (
                    <span className="text-xs text-muted-foreground">no names</span>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
