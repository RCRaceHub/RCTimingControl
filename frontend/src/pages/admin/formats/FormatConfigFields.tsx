import { useState } from 'react';
import { secondsToMinutesText } from '@/lib/minutes';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import type { BumpUpConfig, JumpStartRule, RaceFormatConfig, RaceScoringConfig, StartType, QualifyingType } from '@/lib/adminApi';
import { useScoringSystems } from '@/hooks/admin/useAdminScoringSystems';
import { useFormatDefaults } from '@/hooks/admin/useAdminDefaults';
import { useExperimentFlag } from '@/hooks/admin/useAdminExperimental';

const NO_SYSTEM = 'none';

const START_TYPES: StartType[] = ['STAGGER', 'GRID', 'ROLLING'];
const QUALIFYING_TYPES: QualifyingType[] = ['FTQ', 'ROUND_BY_ROUND', 'FASTEST_LAP', 'CONSECUTIVE_LAPS'];

/** Which part of a format a screen shows: how qualifying runs, or how the finals do. Left out shows all of it. */
export type FormatSlice = 'qualifying' | 'finals';

/** A part of a format the timeline editor shows: its qualifying, its finals, or the settings of the whole class. */
export type FormatPart = FormatSlice | 'class';

/**
 * The settings that apply to the whole class rather than to qualifying or finals: which scoring system it follows and
 * how ties and qualifying points are decided. The timeline editor shows these in their own block; the day planner's
 * slices still list them under qualifying and finals.
 */
const CLASS_FIELDS: Record<RaceFormatConfig['type'], string[]> = {
  TIMED: [],
  BUMP_UP: ['scoringSystemId', 'splitTiedPlaces', 'brcaQualifying', 'winnerScoresZeroInQualifying', 'winnerScoresZeroInLegs', 'doubleWinnerSitsOut', 'lastLegBreaksTies'],
  POINTS_FINALS: ['scoringSystemId', 'splitTiedPlaces', 'brcaQualifying', 'winnerScoresZeroInQualifying', 'winnerScoresZeroInLegs', 'doubleWinnerSitsOut', 'lastLegBreaksTies'],
  SHIKABANE: [],
};

/** True when a format of this type has settings of its own for the whole class. */
export function hasClassSettings(type: RaceFormatConfig['type']): boolean {
  return CLASS_FIELDS[type].length > 0;
}

/**
 * The settings of each format type that belong to its qualifying and to its finals, for the day planner, where a
 * qualifying span shows only the first and a finals span only the second. A setting in neither list is never shown in
 * a slice (the format type and name stay on the class).
 */
const SLICE_FIELDS: Record<RaceFormatConfig['type'], Record<FormatSlice, string[]>> = {
  TIMED: {
    qualifying: ['durationMinutes', 'staggerIntervalSeconds', 'jumpStartRule', 'startType', 'qualifyingType', 'consecutiveLaps'],
    finals: ['durationMinutes', 'finalsStartType'],
  },
  BUMP_UP: {
    qualifying: ['qualifyingHeats', 'heatDurationMinutes', 'maxCarsPerHeat', 'qualifyingGapSeconds', 'rotateHeats', 'firstsTieBreak', 'bestHeatsCount', 'staggerIntervalSeconds', 'jumpStartRule',
      'qualifyingStartType', 'qualifyingType', 'consecutiveLaps', 'brcaQualifying', 'winnerScoresZeroInQualifying'],
    finals: ['finalsGapSeconds', 'scoringSystemId', 'gridSize', 'bumpSpots', 'finalsRounds', 'finalsRoundsCounted', 'finalLegs',
      'legsCounted', 'splitTiedPlaces', 'winnerScoresZeroInLegs', 'doubleWinnerSitsOut', 'lastLegBreaksTies', 'finalsStartType'],
  },
  POINTS_FINALS: {
    qualifying: ['qualifyingHeats', 'heatDurationMinutes', 'maxCarsPerHeat', 'qualifyingGapSeconds', 'rotateHeats', 'firstsTieBreak', 'jumpStartRule', 'qualifyingStartType', 'qualifyingType', 'consecutiveLaps', 'bestHeatsCount',
      'brcaQualifying', 'winnerScoresZeroInQualifying'],
    finals: ['finalsGapSeconds', 'scoringSystemId', 'finalsCount', 'finalDurationMinutes', 'finalsStartType', 'maxRaceWindowSeconds',
      'carsPerFinal', 'finalLegs', 'legsCounted', 'fillTopFirst', 'splitTiedPlaces', 'winnerScoresZeroInLegs', 'doubleWinnerSitsOut', 'lastLegBreaksTies'],
  },
  SHIKABANE: {
    qualifying: ['heatLaps', 'heatDurationMinutes', 'maxCarsPerHeat', 'qualifyingGapSeconds', 'staggerIntervalSeconds', 'jumpStartRule', 'startType', 'falseStartPenaltyPoints',
      'zombieBonusPoints'],
    finals: ['finalsGapSeconds', 'finalsStartType', 'mains', 'mainGridSize', 'promotionSpots', 'zombieRound'],
  },
};


interface Props {
  value: RaceFormatConfig;
  onChange: (next: RaceFormatConfig) => void;
  /** Show only this part of the format, without the type picker (the day planner's span editor, the timeline). */
  slice?: FormatPart;
  /** With a slice: leave the whole-class settings out of qualifying and finals (the timeline shows them as a block). */
  separateClass?: boolean;
}

/**
 * How a Bump Up format's finals are run, as one choice: once, every final several times over (rounds), or only the A
 * final several times (legs). The format stores rounds and legs apart and refuses both, so two number boxes let an
 * official set one and silently lose the other.
 */
function FinalsLayoutField({ value, onChange }: { value: BumpUpConfig; onChange: (next: BumpUpConfig) => void }) {
  const legs = Math.max(1, value.finalLegs ?? 1);
  const rounds = Math.max(1, value.finalsRounds ?? 1);
  const mode = legs > 1 ? 'legs' : rounds > 1 ? 'rounds' : 'once';
  const count = mode === 'legs' ? legs : rounds;
  const counted = mode === 'legs' ? value.legsCounted ?? 0 : value.finalsRoundsCounted ?? 0;

  const setRounds = (n: number) => onChange({ ...value, finalsRounds: n,
    finalsRoundsCounted: Math.min(value.finalsRoundsCounted ?? 0, n),
    // Choosing rounds drops the legs, and with them a scoring system that would put them back
    ...(legs > 1 ? { finalLegs: 0, legsCounted: 0, scoringSystemId: null } : {}) });
  const setLegs = (n: number) => onChange({ ...value, finalLegs: n, legsCounted: Math.min(value.legsCounted ?? 0, n),
    finalsRounds: 1, finalsRoundsCounted: 0, scoringSystemId: null });

  return (
    <div className="col-span-2 grid grid-cols-2 gap-3">
      <div className="col-span-2 space-y-1">
        <Label className="text-xs">How are finals run?</Label>
        <Select value={mode} onValueChange={next => {
          if (next === mode) return;
          if (next === 'rounds') setRounds(2);
          else if (next === 'legs') setLegs(3);
          else onChange({ ...value, finalsRounds: 1, finalsRoundsCounted: 0,
            ...(legs > 1 ? { finalLegs: 0, legsCounted: 0, scoringSystemId: null } : {}) });
        }}>
          <SelectTrigger className="h-8" aria-label="How are finals run?"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="once">Every final once</SelectItem>
            <SelectItem value="rounds">Every final more than once (rounds of finals)</SelectItem>
            <SelectItem value="legs">Only the A final more than once (A final legs)</SelectItem>
          </SelectContent>
        </Select>
      </div>
      {mode !== 'once' && (
        <>
          <CountSelect label={mode === 'legs' ? 'A final legs' : 'Rounds of finals'} value={count} from={2}
            onChange={mode === 'legs' ? setLegs : setRounds} />
          <CountSelect label="How many count" value={counted} from={0} to={count} zero="All of them"
            onChange={n => onChange(mode === 'legs'
              ? { ...value, legsCounted: n, scoringSystemId: null }
              : { ...value, finalsRoundsCounted: n })} />
        </>
      )}
    </div>
  );
}

/** A small whole number picked from a list, so no half-typed value ever changes what the screen shows. */
function CountSelect({ label, value, from, to = 10, zero, onChange }: {
  label: string;
  value: number;
  from: number;
  to?: number;
  zero?: string;
  onChange: (v: number) => void;
}) {
  return (
    <div className="space-y-1">
      <Label className="text-xs">{label}</Label>
      <Select value={String(value)} onValueChange={v => onChange(Number(v))}>
        <SelectTrigger className="h-8" aria-label={label}><SelectValue /></SelectTrigger>
        <SelectContent>
          {Array.from({ length: to - from + 1 }, (_, i) => from + i).map(n => (
            <SelectItem key={n} value={String(n)}>{n === 0 && zero ? zero : n}</SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}

function NumField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: number;
  onChange: (v: number) => void;
}) {
  return (
    <div className="space-y-1">
      <Label className="text-xs">{label}</Label>
      <Input
        type="number"
        value={value}
        onChange={e => onChange(parseInt(e.target.value, 10) || 0)}
        className="h-8"
      />
    </div>
  );
}

/**
 * A pause or window the format stores in seconds, shown and typed in minutes (decimals allowed, so 2.5 is
 * 2 min 30 s) to match the day planner. The draft text is kept while typing so "2." is not cut short.
 */
function MinutesField({
  label,
  seconds,
  onChange,
  maxSeconds = 3600,
}: {
  label: string;
  seconds: number;
  onChange: (seconds: number) => void;
  maxSeconds?: number;
}) {
  const [draft, setDraft] = useState<string | null>(null);
  return (
    <div className="space-y-1">
      <Label className="text-xs">{label}</Label>
      <Input
        type="number"
        min={0}
        max={maxSeconds / 60}
        step="any"
        value={draft ?? secondsToMinutesText(seconds)}
        onChange={e => {
          setDraft(e.target.value);
          const minutes = Number(e.target.value);
          if (e.target.value !== '' && Number.isFinite(minutes)) {
            onChange(Math.round(Math.min(maxSeconds, Math.max(0, minutes * 60))));
          }
        }}
        onBlur={() => setDraft(null)}
        className="h-8"
      />
    </div>
  );
}

function StartTypeField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: StartType;
  onChange: (v: StartType) => void;
}) {
  return (
    <div className="space-y-1">
      <Label className="text-xs">{label}</Label>
      <Select value={value} onValueChange={v => onChange(v as StartType)}>
        <SelectTrigger className="h-8"><SelectValue /></SelectTrigger>
        <SelectContent>
          {START_TYPES.map(s => <SelectItem key={s} value={s}>{s}</SelectItem>)}
        </SelectContent>
      </Select>
    </div>
  );
}

/** Whether any of the format's starts is a stagger, so the jump start rule matters. */
function staggers(config: RaceFormatConfig): boolean {
  switch (config.type) {
    case 'TIMED': return config.startType === 'STAGGER' || config.finalsStartType === 'STAGGER';
    case 'SHIKABANE': return config.startType === 'STAGGER' || config.finalsStartType === 'STAGGER';
    default: return config.qualifyingStartType === 'STAGGER' || config.finalsStartType === 'STAGGER';
  }
}

const JUMP_START_RULES: { value: JumpStartRule; label: string; help: string }[] = [
  {
    value: 'LOSE_EARLY_LAP',
    label: "Lose the early lap; the car's own time starts at its next crossing",
    help: "The early crossing is flagged but not counted. The car's own time runs from its next crossing, so its window ends later than the others'.",
  },
  {
    value: 'KEEP_SLOT_WINDOW',
    label: 'Keep the slot window',
    help: "The early crossing is not counted, but the car's window ends at its slot plus the race length, like a car that started on time. The heat ends with the others.",
  },
  {
    value: 'COUNT_AND_PENALISE',
    label: 'Count it and penalise',
    help: "The early crossing counts as the car's start and the window follows the slot. The referee applies a time or lap penalty from the flag.",
  },
];

/** The jump start rule of a stagger start (#1038): what happens to a car that crosses the line before its turn. */
function JumpStartRuleField({ value, onChange }: { value: JumpStartRule | undefined; onChange: (v: JumpStartRule) => void }) {
  const rule = value ?? 'LOSE_EARLY_LAP';
  const selected = JUMP_START_RULES.find(r => r.value === rule);
  return (
    <div className="col-span-2 space-y-1">
      <Label className="text-xs">If a car jump-starts (stagger start)</Label>
      <Select value={rule} onValueChange={v => onChange(v as JumpStartRule)}>
        <SelectTrigger className="h-8" aria-label="If a car jump-starts"><SelectValue /></SelectTrigger>
        <SelectContent>
          {JUMP_START_RULES.map(r => <SelectItem key={r.value} value={r.value}>{r.label}</SelectItem>)}
        </SelectContent>
      </Select>
      <p className="text-xs text-muted-foreground">{selected?.help}</p>
    </div>
  );
}

/** How many laps in a row Consecutive Laps qualifying adds up; shown only for that qualifying type. */
function ConsecutiveLapsField({ value, onChange }: { value: number; onChange: (v: number) => void }) {
  return (
    <div className="space-y-1">
      <Label htmlFor="consecutive-laps" className="text-xs">Consecutive laps counted</Label>
      <Input
        id="consecutive-laps"
        type="number"
        min={1}
        max={20}
        value={value}
        onChange={e => onChange(Math.max(1, Math.min(20, parseInt(e.target.value, 10) || 1)))}
        className="h-8"
      />
      <p className="text-xs text-muted-foreground">
        Drivers are ranked on their quickest {value} laps in a row within one heat. 1 to 20, default 3.
      </p>
    </div>
  );
}

function QualTypeField({
  value,
  onChange,
}: {
  value: QualifyingType;
  onChange: (v: QualifyingType) => void;
}) {
  return (
    <div className="space-y-1">
      <Label className="text-xs">Qualifying Type</Label>
      <Select value={value} onValueChange={v => onChange(v as QualifyingType)}>
        <SelectTrigger className="h-8"><SelectValue /></SelectTrigger>
        <SelectContent>
          {QUALIFYING_TYPES.map(q => <SelectItem key={q} value={q}>{q.replace('_', ' ')}</SelectItem>)}
        </SelectContent>
      </Select>
    </div>
  );
}

export function FormatConfigFields({ value, onChange, slice, separateClass = false }: Props) {
  const show = (field: string) => {
    if (!slice) return true;
    if (slice === 'class') return CLASS_FIELDS[value.type].includes(field);
    if (separateClass && CLASS_FIELDS[value.type].includes(field)) return false;
    // A timed race is one race for qualifying and finals, so its duration is edited once, under qualifying
    if (separateClass && slice === 'finals' && field === 'durationMinutes') return false;
    return SLICE_FIELDS[value.type][slice].includes(field);
  };

  const { defaultConfigFor } = useFormatDefaults();
  function handleTypeChange(newType: string) {
    const fresh = defaultConfigFor(newType as RaceFormatConfig['type']);
    if (fresh) onChange(fresh);
  }

  const { data: raceSystems } = useScoringSystems('RACE');
  const [legsNotice, setLegsNotice] = useState<string | null>(null);
  const rotateExperiment = useExperimentFlag('rotateHeats');
  const firstsExperiment = useExperimentFlag('firstsTieBreak');
  const firstsField = firstsExperiment && show('firstsTieBreak') && (
    <div className="col-span-2 space-y-1">
      <div className="flex items-center gap-2">
        <Checkbox
          id="firsts-tie-break"
          checked={(value as { firstsTieBreak?: boolean }).firstsTieBreak === true}
          onCheckedChange={checked => patch('firstsTieBreak', checked === true)}
        />
        <Label htmlFor="firsts-tie-break" className="text-xs">Tie on points: most 1sts, then 2nds, then fastest round</Label>
      </div>
      <p className="text-xs text-muted-foreground">
        Used by the Reedy Invitational. Off keeps most laps, then quickest lap.
      </p>
    </div>
  );
  const rotateField = rotateExperiment && show('rotateHeats') && (
    <div className="col-span-2 space-y-1">
      <div className="flex items-center gap-2">
        <Checkbox
          id="rotate-heats"
          checked={(value as { rotateHeats?: boolean }).rotateHeats === true}
          onCheckedChange={checked => patch('rotateHeats', checked === true)}
        />
        <Label htmlFor="rotate-heats" className="text-xs">Rotate heats each round</Label>
      </div>
      <p className="text-xs text-muted-foreground">
        Everyone meets as many different rivals as the heat size allows. Round 1 is the seeded draw; later rounds
        are fixed when the run order is made and don&apos;t depend on results.
      </p>
    </div>
  );

  function patch(key: string, val: unknown) {
    onChange({ ...value, [key]: val } as RaceFormatConfig);
  }

  /** A scoring option changed by hand: the format no longer follows a scoring system. */
  function patchScoring(key: string, val: unknown) {
    onChange({ ...value, [key]: val, scoringSystemId: null } as RaceFormatConfig);
  }

  /** Picks a scoring system and shows its values; the server copies them again on save. */
  function pickSystem(idText: string) {
    if (value.type !== 'POINTS_FINALS' && value.type !== 'BUMP_UP') return;
    setLegsNotice(null);
    if (idText === NO_SYSTEM) {
      onChange({ ...value, scoringSystemId: null });
      return;
    }
    const system = raceSystems?.find(s => String(s.id) === idText);
    if (!system) return;
    const c = system.config as RaceScoringConfig;
    const before = Math.max(1, value.finalLegs ?? 1);
    const after = Math.max(1, c.finalLegs ?? 1);
    const rounds = value.type === 'BUMP_UP' ? Math.max(1, value.finalsRounds ?? 1) : 1;
    // Rounds of finals and A final legs cannot both be run, so the official's rounds win
    const keepRounds = rounds > 1 && after > 1;
    if (keepRounds) {
      setLegsNotice(`${system.name} runs the A final ${after} times. Your ${rounds} rounds of finals are kept, so its `
        + 'other settings were copied and the format is set by hand.');
    } else if (before !== after) {
      setLegsNotice(`${system.name} changes the A final from ${before === 1 ? 'one race' : `${before} legs`} to `
        + `${after === 1 ? 'one race' : `${after} legs`}.`);
    }
    if (value.type === 'BUMP_UP') {
      // A Bump Up format takes the qualifying and A final leg rules; its grid layout is its own
      onChange({
        ...value,
        scoringSystemId: keepRounds ? null : system.id,
        bestHeatsCount: c.bestHeatsCount,
        splitTiedPlaces: c.splitTiedPlaces,
        brcaQualifying: c.type !== 'CLASSIC',
        finalLegs: keepRounds ? value.finalLegs : c.finalLegs,
        legsCounted: keepRounds ? value.legsCounted : c.legsCounted,
        winnerScoresZeroInQualifying: c.winnerScoresZeroInQualifying === true,
        winnerScoresZeroInLegs: c.winnerScoresZeroInLegs === true,
        doubleWinnerSitsOut: c.doubleWinnerSitsOut === true,
        lastLegBreaksTies: c.lastLegBreaksTies === true,
      });
      return;
    }
    onChange({
      ...value,
      scoringSystemId: system.id,
      bestHeatsCount: c.bestHeatsCount,
      splitTiedPlaces: c.splitTiedPlaces,
      brcaQualifying: c.type !== 'CLASSIC',
      maxRaceWindowSeconds: c.maxRaceWindowSeconds,
      finalLegs: c.finalLegs,
      legsCounted: c.legsCounted,
      carsPerFinal: c.carsPerFinal,
      fillTopFirst: c.fillTopFirst,
      winnerScoresZeroInQualifying: c.winnerScoresZeroInQualifying === true,
      winnerScoresZeroInLegs: c.winnerScoresZeroInLegs === true,
      doubleWinnerSitsOut: c.doubleWinnerSitsOut === true,
      lastLegBreaksTies: c.lastLegBreaksTies === true,
    });
  }

  // The Points Finals and Bump Up formats share the scoring system picker and the scoring switches
  const scored = value.type === 'POINTS_FINALS' || value.type === 'BUMP_UP' ? value : null;
  const systemPicker = scored && (show('scoringSystemId') && <div className="col-span-2 space-y-1.5">
            <Label htmlFor="points-scoring-system">Scoring system</Label>
            <Select value={scored.scoringSystemId == null ? NO_SYSTEM : String(scored.scoringSystemId)} onValueChange={pickSystem}>
              <SelectTrigger id="points-scoring-system">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NO_SYSTEM}>Set by hand</SelectItem>
                {(raceSystems ?? []).map(s => (
                  <SelectItem key={s.id} value={String(s.id)}>{s.name}</SelectItem>
                ))}
                {scored.scoringSystemId != null && !(raceSystems ?? []).some(s => s.id === scored.scoringSystemId) && (
                  <SelectItem value={String(scored.scoringSystemId)}>System #{scored.scoringSystemId}</SelectItem>
                )}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              {separateClass
                ? 'Choosing a system fills the scoring options in Qualifying and Finals. Changing one of them by hand stops the format following the system.'
                : 'Choosing a system fills the scoring options below. Changing one of them by hand stops the format following the system.'}
            </p>
            {legsNotice && <p role="alert" className="rounded-md bg-warning/15 p-2 text-xs">{legsNotice}</p>}
          </div>);
  const scoringChecks = scored && (
    <>
          {show('splitTiedPlaces') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-split-ties"
              checked={scored.splitTiedPlaces === true}
              onCheckedChange={checked => patchScoring('splitTiedPlaces', checked === true)}
            />
            <Label htmlFor="points-split-ties" className="text-xs">Tied cars do not share a place</Label>
          </div>
          )}
          {show('brcaQualifying') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-brca-qualifying"
              checked={scored.brcaQualifying === true}
              onCheckedChange={checked => patchScoring('brcaQualifying', checked === true)}
            />
            <Label htmlFor="points-brca-qualifying" className="text-xs">BRCA qualifying (flat DNS points and tie-break)</Label>
          </div>
          )}
          {show('winnerScoresZeroInQualifying') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-zero-qualifying"
              checked={scored.winnerScoresZeroInQualifying === true}
              onCheckedChange={checked => patchScoring('winnerScoresZeroInQualifying', checked === true)}
            />
            <Label htmlFor="points-zero-qualifying" className="text-xs">Qualifying winner scores 0 (then 2, 3, ...)</Label>
          </div>
          )}
          {show('winnerScoresZeroInLegs') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-zero-legs"
              checked={scored.winnerScoresZeroInLegs === true}
              onCheckedChange={checked => patchScoring('winnerScoresZeroInLegs', checked === true)}
            />
            <Label htmlFor="points-zero-legs" className="text-xs">A final leg winner scores 0 (then 2, 3, ...)</Label>
          </div>
          )}
          {show('doubleWinnerSitsOut') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-sit-out"
              checked={scored.doubleWinnerSitsOut === true}
              onCheckedChange={checked => patchScoring('doubleWinnerSitsOut', checked === true)}
            />
            <Label htmlFor="points-sit-out" className="text-xs">Winner of the first two A final legs sits out the third</Label>
          </div>
          )}
          {show('lastLegBreaksTies') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-last-leg"
              checked={scored.lastLegBreaksTies === true}
              onCheckedChange={checked => patchScoring('lastLegBreaksTies', checked === true)}
            />
            <Label htmlFor="points-last-leg" className="text-xs">A tie on leg points goes to the better place in the last leg</Label>
          </div>
          )}
    </>
  );

  return (
    <div className="space-y-4">
      {!slice && <div className="space-y-1.5">
        <Label>Format Type</Label>
        <Select value={value.type} onValueChange={handleTypeChange}>
          <SelectTrigger>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="TIMED">Timed</SelectItem>
            <SelectItem value="BUMP_UP">Bump Up</SelectItem>
            <SelectItem value="POINTS_FINALS">Points Finals</SelectItem>
            <SelectItem value="SHIKABANE">Shikabane</SelectItem>
          </SelectContent>
        </Select>
        <p className="text-xs text-muted-foreground">Changing the type will reset variant-specific fields.</p>
      </div>}

      {value.type === 'TIMED' && (
        <div className="grid grid-cols-2 gap-3 animate-in fade-in duration-200">
          {show('durationMinutes') && <NumField label="Duration (min)" value={value.durationMinutes} onChange={v => patch('durationMinutes', v)} />}
          {show('staggerIntervalSeconds') && <NumField label="Stagger Interval (s)" value={value.staggerIntervalSeconds} onChange={v => patch('staggerIntervalSeconds', v)} />}
          {show('jumpStartRule') && staggers(value) && <JumpStartRuleField value={value.jumpStartRule} onChange={v => patch('jumpStartRule', v)} />}
          {show('startType') && <StartTypeField label="Start Type" value={value.startType} onChange={v => patch('startType', v)} />}
          {show('finalsStartType') && <StartTypeField label="Finals Start" value={value.finalsStartType ?? value.startType} onChange={v => patch('finalsStartType', v)} />}
          {show('qualifyingType') && <QualTypeField value={value.qualifyingType} onChange={v => patch('qualifyingType', v)} />}
          {show('consecutiveLaps') && value.qualifyingType === 'CONSECUTIVE_LAPS' && (
            <ConsecutiveLapsField value={value.consecutiveLaps ?? 3} onChange={v => patch('consecutiveLaps', v)} />
          )}
        </div>
      )}

      {value.type === 'BUMP_UP' && (
        <div className="grid grid-cols-2 gap-3 animate-in fade-in duration-200">
          {show('qualifyingHeats') && <NumField label="Qualifying Heats" value={value.qualifyingHeats} onChange={v => patch('qualifyingHeats', v)} />}
          {show('heatDurationMinutes') && <NumField label="Heat Duration (min)" value={value.heatDurationMinutes} onChange={v => patch('heatDurationMinutes', v)} />}
          {show('maxCarsPerHeat') && <NumField label="Max cars per heat" value={value.maxCarsPerHeat ?? 6} onChange={v => patch('maxCarsPerHeat', Math.min(64, v))} />}
          {show('qualifyingGapSeconds') && <MinutesField label="Gap between qualifying races (min)" seconds={value.qualifyingGapSeconds ?? 120} onChange={v => patch('qualifyingGapSeconds', v)} />}
          {rotateField}
          {firstsField}
          {show('finalsGapSeconds') && <MinutesField label="Gap between finals (min)" seconds={value.finalsGapSeconds ?? 120} onChange={v => patch('finalsGapSeconds', v)} />}
          {systemPicker}
          {show('bestHeatsCount') && <NumField label="Best Heats Count" value={value.bestHeatsCount} onChange={v => patchScoring('bestHeatsCount', v)} />}
          {show('gridSize') && <NumField label="Grid Size" value={value.gridSize} onChange={v => patch('gridSize', v)} />}
          {show('bumpSpots') && <NumField label="Bump Spots" value={value.bumpSpots} onChange={v => patch('bumpSpots', v)} />}
          {show('staggerIntervalSeconds') && <NumField label="Stagger Interval (s)" value={value.staggerIntervalSeconds} onChange={v => patch('staggerIntervalSeconds', v)} />}
          {show('jumpStartRule') && staggers(value) && <JumpStartRuleField value={value.jumpStartRule} onChange={v => patch('jumpStartRule', v)} />}
          {(show('finalsRounds') || show('finalLegs')) && <FinalsLayoutField value={value}
            onChange={next => { setLegsNotice(null); onChange(next); }} />}
          {scoringChecks}
          {show('qualifyingStartType') && <StartTypeField label="Qualifying Start" value={value.qualifyingStartType} onChange={v => patch('qualifyingStartType', v)} />}
          {show('finalsStartType') && <StartTypeField label="Finals Start" value={value.finalsStartType} onChange={v => patch('finalsStartType', v)} />}
          {show('qualifyingType') && <QualTypeField value={value.qualifyingType} onChange={v => patch('qualifyingType', v)} />}
          {show('consecutiveLaps') && value.qualifyingType === 'CONSECUTIVE_LAPS' && (
            <ConsecutiveLapsField value={value.consecutiveLaps ?? 3} onChange={v => patch('consecutiveLaps', v)} />
          )}
        </div>
      )}

      {value.type === 'POINTS_FINALS' && (
        <div className="grid grid-cols-2 gap-3 animate-in fade-in duration-200">
          {systemPicker}
          {show('qualifyingHeats') && <NumField label="Qualifying Heats" value={value.qualifyingHeats} onChange={v => patch('qualifyingHeats', v)} />}
          {show('finalsCount') && <NumField label="Finals Count" value={value.finalsCount} onChange={v => patch('finalsCount', v)} />}
          {show('finalDurationMinutes') && <NumField label="Final Duration (min)" value={value.finalDurationMinutes} onChange={v => patch('finalDurationMinutes', v)} />}
          {show('heatDurationMinutes') && <NumField label="Heat Duration (min)" value={value.heatDurationMinutes} onChange={v => patch('heatDurationMinutes', v)} />}
          {show('maxCarsPerHeat') && <NumField label="Max cars per heat" value={value.maxCarsPerHeat ?? 6} onChange={v => patch('maxCarsPerHeat', Math.min(64, v))} />}
          {show('qualifyingGapSeconds') && <MinutesField label="Gap between qualifying races (min)" seconds={value.qualifyingGapSeconds ?? 120} onChange={v => patch('qualifyingGapSeconds', v)} />}
          {show('jumpStartRule') && staggers(value) && <JumpStartRuleField value={value.jumpStartRule} onChange={v => patch('jumpStartRule', v)} />}
          {rotateField}
          {firstsField}
          {show('finalsGapSeconds') && <MinutesField label="Gap between finals (min)" seconds={value.finalsGapSeconds ?? 120} onChange={v => patch('finalsGapSeconds', v)} />}
          {show('qualifyingStartType') && <StartTypeField label="Qualifying Start" value={value.qualifyingStartType} onChange={v => patch('qualifyingStartType', v)} />}
          {show('finalsStartType') && <StartTypeField label="Finals Start" value={value.finalsStartType} onChange={v => patch('finalsStartType', v)} />}
          {show('qualifyingType') && <QualTypeField value={value.qualifyingType} onChange={v => patch('qualifyingType', v)} />}
          {show('consecutiveLaps') && value.qualifyingType === 'CONSECUTIVE_LAPS' && (
            <ConsecutiveLapsField value={value.consecutiveLaps ?? 3} onChange={v => patch('consecutiveLaps', v)} />
          )}
          {show('bestHeatsCount') && <NumField label="Best Heats Count (0 = all)" value={value.bestHeatsCount ?? 0} onChange={v => patchScoring('bestHeatsCount', v)} />}
          {show('maxRaceWindowSeconds') && <MinutesField label="Max Race Window (min, 0 = none)" seconds={value.maxRaceWindowSeconds ?? 0} maxSeconds={Number.MAX_SAFE_INTEGER} onChange={v => patchScoring('maxRaceWindowSeconds', v)} />}
          {show('carsPerFinal') && <NumField label="Cars per Final (0 = even split)" value={value.carsPerFinal ?? 0} onChange={v => patchScoring('carsPerFinal', v)} />}
          {show('finalLegs') && <NumField label="A Final Legs (1 = single race)" value={value.finalLegs ?? 1} onChange={v => patchScoring('finalLegs', v)} />}
          {show('legsCounted') && <NumField label="Legs Counted (0 = all)" value={value.legsCounted ?? 0} onChange={v => patchScoring('legsCounted', v)} />}
          {show('fillTopFirst') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="points-fill-top-first"
              checked={value.fillTopFirst === true}
              onCheckedChange={checked => patchScoring('fillTopFirst', checked === true)}
            />
            <Label htmlFor="points-fill-top-first" className="text-xs">Fill A first, short lowest final</Label>
          </div>
          )}
          {scoringChecks}
        </div>
      )}

      {value.type === 'SHIKABANE' && (
        <div className="grid grid-cols-2 gap-3 animate-in fade-in duration-200">
          {show('heatLaps') && <NumField label="Heat Laps (0 = timed)" value={value.heatLaps} onChange={v => patch('heatLaps', v)} />}
          {show('heatDurationMinutes') && <NumField label="Heat Duration (min, if timed)" value={value.heatDurationMinutes} onChange={v => patch('heatDurationMinutes', v)} />}
          {show('maxCarsPerHeat') && <NumField label="Max cars per heat" value={value.maxCarsPerHeat ?? 6} onChange={v => patch('maxCarsPerHeat', Math.min(64, v))} />}
          {show('qualifyingGapSeconds') && <MinutesField label="Gap between qualifying races (min)" seconds={value.qualifyingGapSeconds ?? 120} onChange={v => patch('qualifyingGapSeconds', v)} />}
          {show('finalsGapSeconds') && <MinutesField label="Gap between finals (min)" seconds={value.finalsGapSeconds ?? 120} onChange={v => patch('finalsGapSeconds', v)} />}
          {show('staggerIntervalSeconds') && <NumField label="Stagger Interval (s)" value={value.staggerIntervalSeconds} onChange={v => patch('staggerIntervalSeconds', v)} />}
          {show('jumpStartRule') && staggers(value) && <JumpStartRuleField value={value.jumpStartRule} onChange={v => patch('jumpStartRule', v)} />}
          {show('startType') && <StartTypeField label="Start Type" value={value.startType} onChange={v => patch('startType', v)} />}
          {show('finalsStartType') && <StartTypeField label="Mains Start" value={value.finalsStartType ?? value.startType} onChange={v => patch('finalsStartType', v)} />}
          {show('falseStartPenaltyPoints') && <NumField label="False Start Penalty (points)" value={value.falseStartPenaltyPoints} onChange={v => patch('falseStartPenaltyPoints', v)} />}
          {show('zombieBonusPoints') && <NumField label="Zombie Bonus (points)" value={value.zombieBonusPoints} onChange={v => patch('zombieBonusPoints', v)} />}
          {show('mains') && <NumField label="Mains (0 = none, max 3)" value={value.mains} onChange={v => patch('mains', v)} />}
          {show('mainGridSize') && <NumField label="Cars per Main" value={value.mainGridSize} onChange={v => patch('mainGridSize', v)} />}
          {show('promotionSpots') && <NumField label="Promotion Spots" value={value.promotionSpots} onChange={v => patch('promotionSpots', v)} />}
          {show('zombieRound') && (
          <div className="flex items-center gap-2 pt-5">
            <Checkbox
              id="shikabane-zombie-round"
              checked={value.zombieRound}
              onCheckedChange={checked => patch('zombieRound', checked === true)}
            />
            <Label htmlFor="shikabane-zombie-round" className="text-xs">Zombie round before the A main</Label>
          </div>
          )}
        </div>
      )}
    </div>
  );
}
