import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import type { SponsorsHook } from '@/lib/screensApi';

type NumberKey = 'gapMinutes' | 'secondsEach' | 'beforeNextMinutes';

/**
 * The settings of the hook that shows the Sponsors board on the screens when racing is quiet, drawn inside the
 * automatic messages card and saved with it. Off until switched on; it never replaces a page or message an official put
 * up, and heat results replace it. The sponsors are the event's (Admin, Events, Sponsors), else the default overlay
 * theme's.
 */
export function SponsorsHookBlock({ sponsors, screens, onChange }: {
  sponsors: SponsorsHook;
  screens: { id: number; name: string }[] | undefined;
  onChange: (patch: Partial<SponsorsHook>) => void;
}) {
  const numberField = (label: string, key: NumberKey, min: number, max: number) => (
    <Input aria-label={label} type="number" min={min} max={max} className="w-20" value={sponsors[key]}
      onChange={e => onChange({ [key]: Math.min(max, Math.max(min, parseInt(e.target.value, 10) || min)) })} />
  );
  const allScreens = sponsors.screenIds.length === 0;
  // The last ticked screen stays ticked: none ticked would mean every screen
  const toggleScreen = (id: number, on: boolean) =>
    (on || sponsors.screenIds.length > 1) && onChange({ screenIds: on ? [...sponsors.screenIds, id] : sponsors.screenIds.filter(s => s !== id) });
  const tick = (label: string, key: 'whenHeld' | 'dayEnds' | 'longGap') => (
    <Label className="flex items-center gap-2 font-normal">
      <Checkbox checked={sponsors[key]} onCheckedChange={c => onChange({ [key]: c === true })} />
      {label}
    </Label>
  );

  return (
    <div className="space-y-2" role="group" aria-label="Sponsors">
      <div className="flex flex-wrap items-center gap-3">
        <Switch id="auto-sponsors" checked={sponsors.enabled} onCheckedChange={c => onChange({ enabled: c })} />
        <Label htmlFor="auto-sponsors">Show sponsors when racing is quiet</Label>
      </div>
      {sponsors.enabled && (
        <div className="ml-12 space-y-2 text-sm">
          <div className="flex flex-wrap items-center gap-4">
            <span>When:</span>
            {tick('Racing is held (between qualifying and finals)', 'whenHeld')}
            {tick('Before the first heat and after the last', 'dayEnds')}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {tick('The next heat is more than', 'longGap')}
            {numberField('Minutes of a long gap', 'gapMinutes', 1, 120)} minutes away
            <span className="text-muted-foreground">(needs auto run)</span>
          </div>
          <div className="flex flex-wrap items-center gap-4">
            <span className="flex items-center gap-2">
              Each logo for {numberField('Seconds for each logo', 'secondsEach', 2, 60)} seconds
            </span>
            <Label className="flex items-center gap-2 font-normal">
              <input type="radio" name="sponsors-layout" checked={!sponsors.grid} onChange={() => onChange({ grid: false })} />
              One at a time
            </Label>
            <Label className="flex items-center gap-2 font-normal">
              <input type="radio" name="sponsors-layout" checked={sponsors.grid} onChange={() => onChange({ grid: true })} />
              Grid of six
            </Label>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            Take them down {numberField('Minutes before the next heat to take the sponsors down', 'beforeNextMinutes', 0, 60)} minutes
            before the next heat is due, or when a heat is called to the grid
          </div>
          <div className="flex flex-wrap items-center gap-4">
            <span>Send to:</span>
            <Label className="flex items-center gap-2 font-normal">
              <input type="radio" name="sponsors-screens" checked={allScreens} onChange={() => onChange({ screenIds: [] })} />
              All screens
            </Label>
            <Label className="flex items-center gap-2 font-normal">
              <input type="radio" name="sponsors-screens" checked={!allScreens}
                onChange={() => screens?.[0] && onChange({ screenIds: [screens[0].id] })} />
              Only these
            </Label>
            {!allScreens && (screens ?? []).map(sc => (
              <Label key={sc.id} className="flex items-center gap-2 font-normal">
                <Checkbox checked={sponsors.screenIds.includes(sc.id)} onCheckedChange={c => toggleScreen(sc.id, c === true)} />
                {sc.name}
              </Label>
            ))}
          </div>
          <p className="text-xs text-muted-foreground max-w-2xl">
            Uses the event's sponsors (Admin, Events, Sponsors), else the default overlay theme's. Never replaces a message
            or a page an official put up by hand, and heat results replace it. To try it now, use Show a page and pick Sponsors.
          </p>
        </div>
      )}
    </div>
  );
}
