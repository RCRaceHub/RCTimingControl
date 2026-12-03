import { useAdminCompetitorsList } from '@/hooks/admin/useAdminCompetitors';
import { useCreateWalkInEntry } from '@/hooks/admin/useAdminEntries';
import { getApiErrorData, getApiErrorMessage, getApiErrorStatus } from '@/lib/errors';

/** The server's rule for the same name: ignore case and all spacing (#123). */
const sameNameKey = (name: string) => name.replace(/\s+/g, '').toLowerCase();

/** What happened to one quick-add: the warnings to show, or the reason it was refused. */
export type QuickAddOutcome = { ok: true; warnings: string[] } | { ok: false; reason: string };

/**
 * Adds a walk-in from just a name and a primary transponder (experimental switches entryQuickAdd and entryPaste).
 * A name that matches an existing driver exactly (ignoring case and spacing) enters that driver; any other name makes
 * a new one. A name close to an existing driver is never guessed at: the server's possible-duplicate refusal is
 * returned as a reason that points to the Add entry dialog, where the official chooses.
 */
export function useQuickAddEntry(eventId: number, classId: number) {
  const { data: competitors = [] } = useAdminCompetitorsList();
  const create = useCreateWalkInEntry(eventId, classId);

  async function add(name: string, transponder: string): Promise<QuickAddOutcome> {
    const existing = competitors.find(c => sameNameKey(c.displayName) === sameNameKey(name));
    try {
      const result = await create.mutateAsync({
        ...(existing ? { competitorId: existing.id } : { competitorName: name.trim() }),
        primaryTransponder: transponder.trim(),
      });
      return { ok: true, warnings: result.warnings };
    } catch (err) {
      const data = getApiErrorData(err);
      if (getApiErrorStatus(err) === 409 && data?.code === 'POSSIBLE_DUPLICATE_COMPETITOR') {
        const names = (data.matches ?? []).map(m => m.displayName).join(', ');
        return { ok: false, reason: `Looks like an existing driver (${names}). Use Add entry to choose.` };
      }
      return { ok: false, reason: getApiErrorMessage(err, 'Could not add the entry.') };
    }
  }

  return { add };
}
