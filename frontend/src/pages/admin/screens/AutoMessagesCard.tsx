import { useState } from 'react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { useScreenMessageSettings, useScreenMutations, useScreenPlaylists, useScreens } from '@/hooks/admin/useAdminScreens';
import { getApiErrorMessage } from '@/lib/errors';
import type { HeatResultsHook, MessageHooks } from '@/lib/screensApi';
import { SponsorsHookBlock } from './SponsorsHookBlock';

/**
 * The two opt-in hooks into the event flow, both off until switched on here: a hold when the last qualifying heat of
 * an event finishes, and the "Finals are up" action when the finals line-ups are confirmed. Both go to every known
 * screen, run in the background, and are recorded in the audit log. A hold put up this way stays until it is replaced
 * or cleared. A third hook shows each finished heat's results on the chosen screens and takes them down again, and a fourth shows
 * the sponsors when racing is quiet (see {@link SponsorsHookBlock}).
 */
export function AutoMessagesCard() {
  const { data: settings } = useScreenMessageSettings();
  const { data: playlists } = useScreenPlaylists();
  const { data: screenList } = useScreens({ refetchInterval: false });
  const screens = screenList?.screens;
  const m = useScreenMutations();
  // What the official has changed but not yet saved; null while the form shows what is saved
  const [draft, setHooks] = useState<MessageHooks | null>(null);
  const hooks = draft ?? settings?.hooks;

  if (!settings || !hooks) return null;

  async function save() {
    if (!settings || !hooks) return;
    try {
      await m.saveMessageSettings.mutateAsync({ ...settings, hooks });
      setHooks(null);
      toast.success('Automatic messages saved');
    } catch (e) {
      toast.error(getApiErrorMessage(e, 'Could not save the automatic messages.'));
    }
  }

  const heat = hooks.heatResults;
  const setHeat = (patch: Partial<HeatResultsHook>) => setHooks({ ...hooks, heatResults: { ...heat, ...patch } });
  const numberField = (label: string, key: 'pauseSeconds' | 'beforeNextMinutes' | 'maxMinutes', min: number, max: number) => (
    <Input aria-label={label} type="number" min={min} max={max} className="w-20" value={heat[key]}
      onChange={e => setHeat({ [key]: Math.min(max, Math.max(min, parseInt(e.target.value, 10) || min)) })} />
  );
  const allScreens = heat.screenIds.length === 0;
  const toggleScreen = (id: number, on: boolean) =>
    setHeat({ screenIds: on ? [...heat.screenIds, id] : heat.screenIds.filter(s => s !== id) });

  return (
    <div className="space-y-3" role="group" aria-label="Automatic messages">
      <h3 className="text-sm font-medium">Automatic messages</h3>
      <p className="text-xs text-muted-foreground max-w-2xl">
        Off unless you switch them on. The first two go to every screen. What was sent is in the audit log.
      </p>
      <div className="flex flex-wrap items-center gap-3">
        <Switch id="auto-hold" checked={hooks.holdAfterQualifying}
          onCheckedChange={c => setHooks({ ...hooks, holdAfterQualifying: c })} />
        <Label htmlFor="auto-hold">When qualifying ends, put up</Label>
        <Input aria-label="Hold title" className="w-64" value={hooks.holdMessage.title} maxLength={120}
          onChange={e => setHooks({ ...hooks, holdMessage: { ...hooks.holdMessage, title: e.target.value } })} />
        <Input aria-label="Hold text" className="w-64" value={hooks.holdMessage.text ?? ''} maxLength={500}
          onChange={e => setHooks({ ...hooks, holdMessage: { ...hooks.holdMessage, text: e.target.value || null } })} />
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <Switch id="auto-finals" checked={hooks.announceFinals}
          onCheckedChange={c => setHooks({ ...hooks, announceFinals: c })} />
        <Label htmlFor="auto-finals">When the finals are published, push</Label>
        <select aria-label="Finals playlist for the automatic announcement" className="rounded-md border bg-background px-2 py-2 text-sm"
          value={hooks.finalsPlaylistId ?? ''}
          onChange={e => setHooks({ ...hooks, finalsPlaylistId: e.target.value ? Number(e.target.value) : null })}>
          <option value="">no playlist (announce only)</option>
          {(playlists ?? []).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
        </select>
        <span className="text-sm">then announce</span>
        <Input aria-label="Announcement title" className="w-64" value={hooks.finalsMessage.title} maxLength={120}
          onChange={e => setHooks({ ...hooks, finalsMessage: { ...hooks.finalsMessage, title: e.target.value } })} />
        <Input aria-label="Announcement seconds" type="number" min={1} className="w-24" value={hooks.finalsMessage.seconds ?? ''}
          onChange={e => setHooks({ ...hooks, finalsMessage: {
            ...hooks.finalsMessage, seconds: e.target.value ? Math.max(1, parseInt(e.target.value, 10) || 1) : null } })} />
      </div>
      <div className="space-y-2" role="group" aria-label="Heat results">
        <div className="flex flex-wrap items-center gap-3">
          <Switch id="auto-heat" checked={heat.enabled} onCheckedChange={c => setHeat({ enabled: c })} />
          <Label htmlFor="auto-heat">When a heat finishes, show its results</Label>
        </div>
        {heat.enabled && (
          <div className="ml-12 space-y-2 text-sm">
            <div className="flex flex-wrap items-center gap-4">
              <span>Which heats:</span>
              <Label className="flex items-center gap-2 font-normal">
                <Checkbox checked={heat.qualifying} onCheckedChange={c => setHeat({ qualifying: c === true })} />
                Qualifying
              </Label>
              <Label className="flex items-center gap-2 font-normal">
                <Checkbox checked={heat.finals} onCheckedChange={c => setHeat({ finals: c === true })} />
                Finals
              </Label>
              <span className="text-muted-foreground">(practice never)</span>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              Wait {numberField('Seconds before the results go up', 'pauseSeconds', 0, 60)} seconds after the flag, then show the Results board
            </div>
            <div className="flex flex-wrap items-center gap-2">
              Take it down {numberField('Minutes before the next heat', 'beforeNextMinutes', 0, 60)} minutes before the next heat is due
              <span className="text-muted-foreground">(needs auto run; 0 = when the next heat is called to the grid)</span>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              Never leave it up longer than {numberField('Longest minutes', 'maxMinutes', 1, 60)} minutes
            </div>
            <div className="flex flex-wrap items-center gap-4">
              <span>Send to:</span>
              <Label className="flex items-center gap-2 font-normal">
                <input type="radio" name="heat-screens" checked={allScreens} onChange={() => setHeat({ screenIds: [] })} />
                All screens
              </Label>
              <Label className="flex items-center gap-2 font-normal">
                <input type="radio" name="heat-screens" checked={!allScreens}
                  onChange={() => screens?.[0] && setHeat({ screenIds: [screens[0].id] })} />
                Only these
              </Label>
              {!allScreens && (screens ?? []).map(sc => (
                <Label key={sc.id} className="flex items-center gap-2 font-normal">
                  <Checkbox checked={heat.screenIds.includes(sc.id)} onCheckedChange={c => toggleScreen(sc.id, c === true)} />
                  {sc.name}
                </Label>
              ))}
            </div>
            <p className="text-xs text-muted-foreground max-w-2xl">
              Never replaces a message or a page an official put up by hand. Saved with the other automatic messages.
            </p>
          </div>
        )}
      </div>
      <SponsorsHookBlock sponsors={hooks.sponsors} screens={screens}
        onChange={patch => setHooks({ ...hooks, sponsors: { ...hooks.sponsors, ...patch } })} />
      <Button variant="outline" size="sm" disabled={m.saveMessageSettings.isPending} onClick={() => void save()}>
        Save automatic messages
      </Button>
    </div>
  );
}
