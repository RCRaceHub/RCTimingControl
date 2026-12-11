import { useState } from 'react';
import { Loader2, Plus, Volume2, X } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Input } from '@/components/ui/input';
import { QueryError } from '@/components/QueryError';
import { useConfirm } from '@/components/ConfirmDialog';
import { useSpokenAbbreviations } from '@/hooks/admin/useSpokenAbbreviations';
import { speakPreview } from '@/lib/audioOutput';
import { getApiErrorMessage } from '@/lib/errors';
import type { SpokenAbbreviation } from '@/lib/audioApi';

/**
 * The words to say for abbreviations in class and race names, such as 2WD as "two wheel drive" (AUDIO-29). Edits are
 * kept in the card until Save; Play says the spoken form so it can be checked first.
 */
export function SpokenAbbreviationsCard() {
  const { query, save, reset } = useSpokenAbbreviations();
  const { confirm, dialog } = useConfirm();
  const [edits, setEdits] = useState<SpokenAbbreviation[] | null>(null);
  const rows = edits ?? query.data ?? [];

  if (query.isError) {
    return <QueryError message="Failed to load the abbreviations." onRetry={() => query.refetch()} />;
  }

  const change = (index: number, patch: Partial<SpokenAbbreviation>) =>
    setEdits(rows.map((r, i) => (i === index ? { ...r, ...patch } : r)));

  const onSave = () =>
    save.mutate(rows, {
      onSuccess: () => {
        setEdits(null);
        toast.success('Abbreviations saved.');
      },
      onError: (err) => toast.error(getApiErrorMessage(err, 'Failed to save the abbreviations.')),
    });

  const onReset = async () => {
    if (!(await confirm({ title: 'Restore the built-in list?', description: 'Your own entries are replaced.' }))) return;
    reset.mutate(undefined, {
      onSuccess: () => {
        setEdits(null);
        toast.success('Built-in abbreviations restored.');
      },
      onError: (err) => toast.error(getApiErrorMessage(err, 'Failed to restore the built-ins.')),
    });
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle>Spoken abbreviations</CardTitle>
        <p className="text-sm text-muted-foreground">
          When a call is spoken, each written form is said as the spoken one, so "2WD Buggy" is said "two wheel drive
          buggy". Whole words only, capitals ignored. Screens, printouts and exports keep the short form.
        </p>
      </CardHeader>
      <CardContent className="space-y-3">
        {query.isLoading ? (
          <Loader2 className="h-4 w-4 animate-spin" aria-label="Loading" />
        ) : (
          rows.map((row, i) => (
            <div key={i} className="flex items-center gap-2">
              <Input
                className="w-32"
                aria-label={`Written form ${i + 1}`}
                maxLength={60}
                value={row.written}
                onChange={(e) => change(i, { written: e.target.value })}
              />
              <Input
                aria-label={`Spoken form ${i + 1}`}
                maxLength={60}
                value={row.spoken}
                onChange={(e) => change(i, { spoken: e.target.value })}
              />
              <Button
                variant="outline"
                size="icon"
                aria-label={`Play ${row.written}`}
                disabled={!row.spoken.trim()}
                onClick={() => speakPreview(row.spoken, 1)}
              >
                <Volume2 className="h-4 w-4" aria-hidden="true" />
              </Button>
              <Button
                variant="outline"
                size="icon"
                aria-label={`Remove ${row.written}`}
                onClick={() => setEdits(rows.filter((_, j) => j !== i))}
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </Button>
            </div>
          ))
        )}
        <div className="flex flex-wrap gap-2 pt-2">
          <Button variant="outline" onClick={() => setEdits([...rows, { written: '', spoken: '' }])}>
            <Plus className="mr-1 h-4 w-4" aria-hidden="true" />
            Add abbreviation
          </Button>
          <Button onClick={onSave} disabled={edits === null || save.isPending}>
            Save abbreviations
          </Button>
          <Button variant="outline" onClick={onReset} disabled={reset.isPending}>
            Restore built-ins
          </Button>
        </div>
      </CardContent>
      {dialog}
    </Card>
  );
}
