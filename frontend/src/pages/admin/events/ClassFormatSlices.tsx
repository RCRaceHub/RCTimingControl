import { useState } from 'react';

import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { FormatConfigFields } from '@/pages/admin/formats/FormatConfigFields';
import { useFormatDefaults } from '@/hooks/admin/useAdminDefaults';
import type { FormatSlice } from '@/pages/admin/formats/FormatConfigFields';
import type { RaceFormatConfig } from '@/lib/adminApi';

const TYPE_NAMES: Record<RaceFormatConfig['type'], string> = {
  TIMED: 'Timed',
  BUMP_UP: 'Bump Up',
  POINTS_FINALS: 'Points Finals',
  SHIKABANE: 'Shikabane',
};

/** A format as text that does not depend on the order its keys were written in. */
function stableKey(format: RaceFormatConfig): string {
  return JSON.stringify(Object.entries(format).sort(([a], [b]) => a.localeCompare(b)));
}

interface Props {
  slice: FormatSlice;
  /** The classes of one group, in order, each with the name shown for it. */
  classes: { id: number; name: string }[];
  formats: Record<number, RaceFormatConfig>;
  readOnly: boolean;
  onChange: (eventClassId: number, format: RaceFormatConfig) => void;
}

/**
 * The slice of each class's race format that a qualifying or finals span shows (#869): a qualifying span the settings
 * for how qualifying runs, a finals span how the finals do. Classes of a group whose formats are the same share one
 * editor; a class whose format differs shows its own under its name. Edits change the class's event format and are
 * saved with the plan. Changing a class's format type asks first whether to start from the new format's settings or
 * keep the ones both formats share.
 */
export function ClassFormatSlices({ slice, classes, formats, readOnly, onChange }: Props) {
  const known = classes.filter(c => formats[c.id]);
  if (known.length === 0) {
    return <p className="text-xs text-muted-foreground">These classes have no race format yet.</p>;
  }
  // Classes whose whole format matches are edited once
  const clusters: { key: string; classes: typeof known }[] = [];
  for (const c of known) {
    const key = stableKey(formats[c.id]);
    const cluster = clusters.find(k => k.key === key);
    if (cluster) cluster.classes.push(c);
    else clusters.push({ key, classes: [c] });
  }
  return (
    <div className="space-y-2">
      {clusters.map(cluster => (
        <ClusterSlice key={cluster.classes.map(c => c.id).join('-')} slice={slice} cluster={cluster.classes}
          format={formats[cluster.classes[0].id]} showNames={clusters.length > 1 || known.length > 1}
          readOnly={readOnly}
          onChange={format => cluster.classes.forEach(c => onChange(c.id, format))} />
      ))}
    </div>
  );
}

function ClusterSlice({ slice, cluster, format, showNames, readOnly, onChange }: {
  slice: FormatSlice;
  cluster: { id: number; name: string }[];
  format: RaceFormatConfig;
  showNames: boolean;
  readOnly: boolean;
  onChange: (format: RaceFormatConfig) => void;
}) {
  // A type picked but not yet confirmed
  const [pending, setPending] = useState<RaceFormatConfig['type'] | null>(null);

  const { defaultConfigFor } = useFormatDefaults();
  const switchTo = (type: RaceFormatConfig['type'], keepShared: boolean) => {
    const fresh = defaultConfigFor(type);
    if (!fresh) return;
    if (!keepShared) {
      onChange(fresh);
    } else {
      // Keep each setting both formats have, so heat lengths and start types survive the change
      const shared = Object.fromEntries(Object.entries(format).filter(([key]) => key !== 'type' && key in fresh));
      onChange({ ...fresh, ...shared } as RaceFormatConfig);
    }
    setPending(null);
  };

  return (
    <div className="space-y-2 rounded-md bg-muted/40 p-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="text-xs uppercase text-muted-foreground">
          {showNames ? cluster.map(c => c.name).join(' · ') : 'Rules'}
          {' · '}{slice === 'qualifying' ? 'qualifying' : 'finals'}
        </div>
        <div className="flex items-center gap-2">
          <Label className="text-xs">Format</Label>
          <Select value={pending ?? format.type} disabled={readOnly}
            onValueChange={v => (v === format.type ? setPending(null) : setPending(v as RaceFormatConfig['type']))}>
            <SelectTrigger className="h-8 w-40" aria-label={`Format of ${cluster.map(c => c.name).join(', ')}`}><SelectValue /></SelectTrigger>
            <SelectContent>
              {(Object.keys(TYPE_NAMES) as RaceFormatConfig['type'][]).map(t => (
                <SelectItem key={t} value={t}>{TYPE_NAMES[t]}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>
      {pending && (
        <div role="alert" className="flex flex-wrap items-center gap-2 rounded-md border bg-background p-2 text-sm">
          <span>Change to {TYPE_NAMES[pending]}?</span>
          <Button size="sm" variant="outline" onClick={() => switchTo(pending, false)}>Start from its settings</Button>
          <Button size="sm" variant="outline" onClick={() => switchTo(pending, true)}>Keep shared settings</Button>
          <Button size="sm" variant="ghost" onClick={() => setPending(null)}>Cancel</Button>
        </div>
      )}
      <fieldset disabled={readOnly} className="min-w-0 border-0 p-0">
        <FormatConfigFields value={format} onChange={onChange} slice={slice} />
      </fieldset>
    </div>
  );
}
