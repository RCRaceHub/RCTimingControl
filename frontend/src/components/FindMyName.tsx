// "Find my name" for spectators (experimental switch findMyName): one box, remembered on this phone only, that
// highlights the person's rows in every results list.
import { X } from 'lucide-react';

import { Input } from '@/components/ui/input';
import { useMyName } from '@/hooks/useMyName';

export function FindMyName() {
  const { enabled, name, setName } = useMyName();
  if (!enabled) return null;
  return (
    <div className="mb-4 flex items-center gap-2 print:hidden">
      <Input
        aria-label="Find my name"
        placeholder="Find my name…"
        value={name}
        onChange={e => setName(e.target.value)}
        className="max-w-xs"
      />
      {name && (
        <button type="button" aria-label="Clear my name" onClick={() => setName('')} className="text-muted-foreground">
          <X className="h-4 w-4" />
        </button>
      )}
      <span className="text-xs text-muted-foreground">Kept on this phone only.</span>
    </div>
  );
}
