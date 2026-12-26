// Transponder swap for an existing entry: find the entry with the search, then change, remove or add any of its
// numbers from the list. An entry can hold any number of transponders, so each row is a place in that list (#1177).
// Each refusal (entry gone, number in use by another competitor, and so on) gets its own message rather than one
// generic error.
import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import {
  swapTransponderAt,
  type EntrySearchResult,
  type TransponderSwapResponse,
} from '@/lib/raceControlApi';
import EntrySearch from './EntrySearch';
import { transponderNumbers } from './transponderLabel';

type SwapResult =
  | { kind: 'success'; response: TransponderSwapResponse }
  | { kind: 'error'; message: string };

const ERROR_MESSAGES: Record<string, string> = {
  entry_not_found: 'Entry not found.',
  entry_withdrawn: 'That entry was withdrawn.',
  transponder_already_assigned:
    'That transponder is already used by another competitor in this event.',
  no_such_position:
    "This entry's transponders have changed since they were listed. Choose the entry again to see them.",
  same_as_other_transponder: "That number is already this entry's other transponder.",
  primary_required: 'The primary transponder can be replaced but not removed.',
  race_under_way:
    "This driver's race is under way. A transponder is never changed during a race: change it once the race has finished.",
};

function errorMessageFrom(err: unknown): string {
  const code = (err as { response?: { data?: { error?: string } } })?.response?.data?.error;
  return (code && ERROR_MESSAGES[code]) || 'Something went wrong. Please try again.';
}

/** The entry with the number at a 1-based place in its list changed, or taken off when the number is null. */
function withNumberAt(entry: EntrySearchResult, position: number, number: string | null): EntrySearchResult {
  const list = [...transponderNumbers(entry)];
  if (number) {
    list[position - 1] = number;
  } else {
    list.splice(position - 1, 1);
  }
  const named = (i: number) => list[i] ?? null;
  return {
    ...entry,
    transponders: list,
    transponderNumber: named(0) ?? entry.transponderNumber,
    secondaryTransponderNumber: named(1),
    thirdTransponderNumber: named(2),
    fourthTransponderNumber: named(3),
    // A swap to the booking's number settles the difference the import flagged
    importedTransponderNumber:
      position === 1 && number === entry.importedTransponderNumber ? null : entry.importedTransponderNumber,
    importedSecondaryTransponderNumber:
      position === 2 && number === entry.importedSecondaryTransponderNumber
        ? null
        : entry.importedSecondaryTransponderNumber,
  };
}

export default function TransponderSwap({ eventId }: { eventId: number }) {
  const queryClient = useQueryClient();
  const [selectedEntry, setSelectedEntry] = useState<EntrySearchResult | null>(null);
  // The place being changed, counting from 1; one past the last is the "add" box
  const [editing, setEditing] = useState<number | null>(null);
  const [draft, setDraft] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<SwapResult | null>(null);

  function handleSelect(entry: EntrySearchResult) {
    setSelectedEntry(entry);
    setEditing(null);
    setResult(null);
    setDraft('');
  }

  async function save(position: number, number: string) {
    if (!selectedEntry) return;
    const numbers = transponderNumbers(selectedEntry);
    const trimmed = number.trim();
    // Blank only means something after the primary: it removes the number
    if (!trimmed && position === 1) {
      setResult({ kind: 'error', message: ERROR_MESSAGES.primary_required });
      return;
    }
    setSubmitting(true);
    setResult(null);
    try {
      const response = await swapTransponderAt(
        eventId,
        selectedEntry.entryId,
        position,
        trimmed,
        numbers[position - 1],
      );
      setResult({ kind: 'success', response });
      setSelectedEntry(withNumberAt(selectedEntry, position, response.newTransponderNumber));
      setEditing(null);
      setDraft('');
      void queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.all });
    } catch (err) {
      setResult({ kind: 'error', message: errorMessageFrom(err) });
    } finally {
      setSubmitting(false);
    }
  }

  function handleSubmit(e: FormEvent, position: number) {
    e.preventDefault();
    void save(position, draft);
  }

  const numbers = selectedEntry ? transponderNumbers(selectedEntry) : [];

  return (
    <div className="flex flex-col gap-4">
      {!selectedEntry ? (
        <EntrySearch eventId={eventId} onSelect={handleSelect} />
      ) : (
        <div className="flex flex-col gap-3">
          <p className="text-sm text-muted-foreground">
            {selectedEntry.competitorName}, {selectedEntry.className}
          </p>

          <ul className="flex flex-col gap-2" aria-label="Transponders">
            {numbers.map((number, index) => {
              const position = index + 1;
              return (
                <li key={position} className="flex flex-wrap items-center gap-2 rounded-md border p-2 text-sm">
                  <span className="w-24 text-muted-foreground">
                    {position === 1 ? '1 Primary' : position}
                  </span>
                  {editing === position ? (
                    <form onSubmit={(e) => handleSubmit(e, position)} className="flex items-center gap-2">
                      <Input
                        aria-label={`New number for place ${position}`}
                        value={draft}
                        onChange={(e) => setDraft(e.target.value)}
                        className="w-40"
                        autoFocus
                      />
                      <Button type="submit" size="sm" disabled={submitting}>
                        {submitting ? 'Saving…' : 'Save'}
                      </Button>
                      <Button type="button" size="sm" variant="outline" onClick={() => setEditing(null)}>
                        Cancel
                      </Button>
                    </form>
                  ) : (
                    <>
                      <span className="font-mono">#{number}</span>
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        aria-label={`Change number ${position}`}
                        onClick={() => {
                          setEditing(position);
                          setDraft(number);
                          setResult(null);
                        }}
                      >
                        Change
                      </Button>
                      {position > 1 && (
                        <Button
                          type="button"
                          size="sm"
                          variant="outline"
                          aria-label={`Remove number ${position}`}
                          disabled={submitting}
                          onClick={() => void save(position, '')}
                        >
                          Remove
                        </Button>
                      )}
                    </>
                  )}
                </li>
              );
            })}
          </ul>

          <form onSubmit={(e) => handleSubmit(e, numbers.length + 1)} className="flex items-center gap-2">
            <Input
              aria-label="New transponder number"
              placeholder="Add another number"
              value={editing === null ? draft : ''}
              disabled={editing !== null}
              onChange={(e) => setDraft(e.target.value)}
              className="w-48"
            />
            <Button type="submit" size="sm" disabled={submitting || editing !== null || !draft.trim()}>
              + Add
            </Button>
          </form>

          <div>
            <Button
              type="button"
              variant="outline"
              onClick={() => {
                setSelectedEntry(null);
                setResult(null);
              }}
            >
              Choose a different entry
            </Button>
          </div>

          {result?.kind === 'success' && (
            <p className="text-sm font-medium text-success">{successMessage(result.response)}</p>
          )}
          {result?.kind === 'error' && <p className="text-sm text-destructive">{result.message}</p>}
        </div>
      )}
    </div>
  );
}

function successMessage({
  oldTransponderNumber: from,
  newTransponderNumber: to,
}: TransponderSwapResponse): string {
  if (from === to) return 'No change: that is already the number.';
  if (!to) return `Removed transponder #${from}.`;
  if (!from) return `Added transponder #${to}.`;
  return `Swapped #${from} → #${to}.`;
}
