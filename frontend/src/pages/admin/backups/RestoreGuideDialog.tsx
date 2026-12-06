// Guided steps for restoring one backup (experimental switch restoreGuide): the exact commands for the chosen
// backup, to copy one at a time. The page never runs them: a restore replaces everything and needs the app stopped.
import { useState } from 'react';
import { Copy } from 'lucide-react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { restoreSteps, type RestoreSystem } from '@/lib/restoreSteps';
import { formatDateTime } from '@/lib/dates';
import type { BackupFileDto } from '@/lib/adminApi';

const SYSTEMS: { id: RestoreSystem; label: string }[] = [
  { id: 'windows', label: 'Windows' },
  { id: 'macos', label: 'macOS' },
  { id: 'linux', label: 'Linux' },
];

/** The system the browser is on, as a first guess; the official can pick another. */
function guessSystem(): RestoreSystem {
  const platform = typeof navigator === 'undefined' ? '' : navigator.userAgent;
  if (/Mac/i.test(platform)) return 'macos';
  if (/Linux|X11/i.test(platform) && !/Android/i.test(platform)) return 'linux';
  return 'windows';
}

interface Props {
  backup: BackupFileDto | null;
  directory: string;
  onClose: () => void;
}

export function RestoreGuideDialog({ backup, directory, onClose }: Props) {
  const [system, setSystem] = useState<RestoreSystem>(guessSystem);
  if (!backup) return null;
  const steps = restoreSteps(system, directory, backup.name);

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      toast.success('Copied.');
    } catch {
      toast.error('Could not copy. Select the command and copy it by hand.');
    }
  }

  const rows = [
    { n: 1, title: 'Stop the app', command: steps.stop },
    { n: 2, title: 'Restore this backup', command: steps.restore },
    { n: 3, title: 'Start the app again', command: steps.start },
  ];

  return (
    <Dialog open onOpenChange={open => { if (!open) onClose(); }}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>Restore the backup from {formatDateTime(backup.createdAt)}</DialogTitle>
          <DialogDescription>
            This replaces everything with that backup: entries, results and settings made since are lost. The current
            database is kept beside the restored one. Nothing happens from this page; run these three commands in order.
          </DialogDescription>
        </DialogHeader>
        <div role="group" aria-label="System" className="inline-flex w-fit overflow-hidden rounded-md border border-input text-sm">
          {SYSTEMS.map(s => (
            <button key={s.id} type="button" aria-pressed={system === s.id} onClick={() => setSystem(s.id)}
              className={system === s.id ? 'bg-primary px-3 py-1 text-primary-foreground' : 'bg-background px-3 py-1'}>
              {s.label}
            </button>
          ))}
        </div>
        <p className="text-xs text-muted-foreground">{steps.note}</p>
        <ol className="space-y-3">
          {rows.map(row => (
            <li key={row.n} className="space-y-1">
              <p className="text-sm font-medium">{row.n}. {row.title}</p>
              <div className="flex items-start gap-2">
                <code className="min-w-0 flex-1 break-all rounded bg-muted px-2 py-1.5 text-xs">{row.command}</code>
                <Button size="icon-sm" variant="outline" aria-label={`Copy step ${row.n}`} onClick={() => copy(row.command)}>
                  <Copy className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
            </li>
          ))}
        </ol>
      </DialogContent>
    </Dialog>
  );
}
