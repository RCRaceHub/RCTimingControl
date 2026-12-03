import { useId, useState } from 'react';
import type { KeyboardEvent } from 'react';

import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { cn } from '@/lib/utils';
import type { RaceFormatConfig } from '@/lib/adminApi';
import { FormatConfigFields, hasClassSettings } from './FormatConfigFields';
import { useFormatDefaults } from '@/hooks/admin/useAdminDefaults';
import type { FormatPart } from './FormatConfigFields';
import { partSummary } from './partSummary';

const TYPE_NAMES: Record<RaceFormatConfig['type'], string> = {
  TIMED: 'Timed',
  BUMP_UP: 'Bump Up',
  POINTS_FINALS: 'Points Finals',
  SHIKABANE: 'Shikabane',
};

const PART_TITLES: Record<FormatPart, string> = { qualifying: 'Qualifying', finals: 'Finals', class: 'Class' };

/** Theme-token styling of each block, matching the planner's qualifying and finals colours. */
const PART_STYLES: Record<FormatPart, string> = {
  qualifying: 'bg-info/15 text-info',
  finals: 'bg-warning/15 text-warning',
  class: 'bg-muted text-muted-foreground',
};

interface Props {
  value: RaceFormatConfig;
  onChange: (next: RaceFormatConfig) => void;
}

/**
 * The race format editor of a format template laid out as the class runs (#869): a strip of Qualifying, Finals and,
 * where the format has any, Class blocks, each with a line saying what it is set to. Clicking a block opens only the
 * settings that apply to that part, so a setting is never mixed in with ones for a different part of the meeting.
 * Practice is not a block: its rules belong to the day plan. Used by the format templates page; edits go straight to
 * the parent form, which saves everything with one button.
 */
export function FormatTimeline({ value, onChange }: Props) {
  const { defaultConfigFor, ready } = useFormatDefaults();
  const [selected, setSelected] = useState<FormatPart>('qualifying');
  const parts: FormatPart[] = hasClassSettings(value.type) ? ['qualifying', 'finals', 'class'] : ['qualifying', 'finals'];
  // A type with no class block can leave the class block selected
  const part = parts.includes(selected) ? selected : 'qualifying';
  const typeId = useId();

  /** Arrow keys, Home and End move between the tabs, as for any tab strip. */
  const onKeyDown = (e: KeyboardEvent<HTMLButtonElement>) => {
    const at = parts.indexOf(part);
    const next = e.key === 'ArrowRight' ? (at + 1) % parts.length
      : e.key === 'ArrowLeft' ? (at + parts.length - 1) % parts.length
      : e.key === 'Home' ? 0 : e.key === 'End' ? parts.length - 1 : -1;
    if (next < 0) return;
    e.preventDefault();
    setSelected(parts[next]);
    (e.currentTarget.parentElement?.children[next] as HTMLElement | undefined)?.focus();
  };

  return (
    <div className="space-y-3">
      <div className="space-y-1.5">
        <Label htmlFor={typeId}>Format Type</Label>
        <Select value={value.type} disabled={!ready}
                onValueChange={t => { const fresh = defaultConfigFor(t as RaceFormatConfig['type']); if (fresh) onChange(fresh); }}>
          <SelectTrigger id={typeId}><SelectValue /></SelectTrigger>
          <SelectContent>
            {(Object.keys(TYPE_NAMES) as RaceFormatConfig['type'][]).map(t => (
              <SelectItem key={t} value={t}>{TYPE_NAMES[t]}</SelectItem>
            ))}
          </SelectContent>
        </Select>
        <p className="text-xs text-muted-foreground">Changing the type will reset variant-specific fields.</p>
      </div>
      <div role="tablist" aria-label="Parts of the format" className="flex flex-wrap gap-1">
        {parts.map(p => (
          <button key={p} type="button" role="tab" aria-selected={p === part} tabIndex={p === part ? 0 : -1} onKeyDown={onKeyDown} data-testid={`format-part-${p}`}
            onClick={() => setSelected(p)}
            className={cn('min-w-24 flex-1 rounded-md px-3 py-2 text-left text-sm font-semibold', PART_STYLES[p],
              p === part && 'ring-2 ring-foreground')}>
            {PART_TITLES[p]}
            <span className="block text-xs font-normal opacity-80">{partSummary(value, p)}</span>
          </button>
        ))}
      </div>
      <div role="tabpanel" aria-label={`${PART_TITLES[part]} settings`} tabIndex={0} className="rounded-md border p-3">
        <FormatConfigFields value={value} onChange={onChange} slice={part} separateClass />
      </div>
    </div>
  );
}
