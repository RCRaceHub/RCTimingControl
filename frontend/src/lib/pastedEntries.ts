/** One line of a pasted driver list: the name as typed and the transponder number. */
export interface PastedEntry {
  name: string;
  transponder: string;
}

/** The lines that could not be read, with the text as pasted and why. */
export interface PastedEntryProblem {
  line: string;
  reason: string;
}

/**
 * Reads a pasted list of drivers, one per line, as {@code name, number}. The separator is a tab (from a
 * spreadsheet), a semicolon or the last comma on the line; the number is the part after it. Blank lines are skipped,
 * and a line with no name or no number is reported instead of guessed at. The list is for one class, so the same
 * name or the same number twice is reported (one driver may race in several classes, but by pasting into each).
 * A number must be letters, digits or dashes with at least one digit, which also leaves out a spreadsheet's
 * header row and extra columns.
 */
export function parsePastedEntries(text: string): { entries: PastedEntry[]; problems: PastedEntryProblem[] } {
  const entries: PastedEntry[] = [];
  const problems: PastedEntryProblem[] = [];
  const seen = new Set<string>();
  const names = new Set<string>();
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line) continue;
    const cut = line.includes('\t') ? line.lastIndexOf('\t') : line.includes(';') ? line.lastIndexOf(';') : line.lastIndexOf(',');
    const name = cut < 0 ? line : line.slice(0, cut).trim();
    const transponder = cut < 0 ? '' : line.slice(cut + 1).trim();
    if (!name || !/^(?=.*\d)[A-Za-z0-9-]+$/.test(transponder)) {
      problems.push({ line, reason: 'Needs a name and a transponder number, like "Sam Speed, 123456".' });
    } else if (names.has(name.replace(/\s+/g, '').toLowerCase())) {
      problems.push({ line, reason: `${name} is already earlier in the list.` });
    } else if (seen.has(transponder)) {
      problems.push({ line, reason: `Transponder ${transponder} is already earlier in the list.` });
    } else {
      seen.add(transponder);
      names.add(name.replace(/\s+/g, '').toLowerCase());
      entries.push({ name, transponder });
    }
  }
  return { entries, problems };
}
