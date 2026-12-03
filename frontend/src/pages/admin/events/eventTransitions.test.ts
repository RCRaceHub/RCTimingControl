import { describe, expect, it } from 'vitest';
import { offeredTransitions, startMeetingPath, startNeedsEntriesWarning, transitionLabelFor } from './eventTransitions';

const labels = {
  DRAFT: 'Re-open as Draft',
  PUBLISHED: 'Publish Event',
  OPEN: 'Open Entries',
  ENTRIES_CLOSED: 'Close Entries',
  IN_PROGRESS: 'Start Event',
  COMPLETED: 'Complete Event',
} as const;

describe('offeredTransitions', () => {
  it('offers a RaceHub draft only the start', () => {
    expect(offeredTransitions({ racehubLinked: true, allowedTransitions: ['PUBLISHED', 'IN_PROGRESS'] }))
      .toEqual(['IN_PROGRESS']);
  });

  it('offers an unlinked draft what the server allows', () => {
    expect(offeredTransitions({ racehubLinked: false, allowedTransitions: ['PUBLISHED'] })).toEqual(['PUBLISHED']);
  });

  it('keeps the finish for a running RaceHub meeting', () => {
    expect(offeredTransitions({ racehubLinked: true, allowedTransitions: ['COMPLETED'] })).toEqual(['COMPLETED']);
  });

  it('offers a RaceHub meeting published the old way Re-open as Draft and the start', () => {
    expect(offeredTransitions({ racehubLinked: true, allowedTransitions: ['OPEN', 'DRAFT', 'IN_PROGRESS'] }))
      .toEqual(['DRAFT', 'IN_PROGRESS']);
  });

  it('offers a RaceHub meeting opened the old way only the start', () => {
    expect(offeredTransitions({ racehubLinked: true, allowedTransitions: ['ENTRIES_CLOSED', 'IN_PROGRESS'] }))
      .toEqual(['IN_PROGRESS']);
  });
});

describe('transitionLabelFor', () => {
  it('calls the start of a RaceHub meeting Start meeting', () => {
    expect(transitionLabelFor('IN_PROGRESS', { racehubLinked: true }, labels)).toBe('Start meeting');
  });

  it('keeps Start Event for any other event', () => {
    expect(transitionLabelFor('IN_PROGRESS', { racehubLinked: false }, labels)).toBe('Start Event');
  });
});

describe('startNeedsEntriesWarning', () => {
  it('warns when a RaceHub meeting has never imported entries', () => {
    expect(startNeedsEntriesWarning('IN_PROGRESS', { racehubLinked: true, racehubLastImportAt: null })).toBe(true);
  });

  it('does not warn once entries have been imported', () => {
    expect(startNeedsEntriesWarning('IN_PROGRESS', {
      racehubLinked: true, racehubLastImportAt: '2026-11-17T10:00:00Z',
    })).toBe(false);
  });

  it('does not warn for an unlinked event or another move', () => {
    expect(startNeedsEntriesWarning('IN_PROGRESS', { racehubLinked: false, racehubLastImportAt: null })).toBe(false);
    expect(startNeedsEntriesWarning('COMPLETED', { racehubLinked: true, racehubLastImportAt: null })).toBe(false);
  });
});

describe('startMeetingPath', () => {
  const base = { racehubLinked: false, allowedTransitions: ['PUBLISHED' as const] };

  it('runs a draft through publish, open, close and start', () => {
    expect(startMeetingPath({ ...base, status: 'DRAFT' })).toEqual(['PUBLISHED', 'OPEN', 'ENTRIES_CLOSED', 'IN_PROGRESS']);
  });

  it('continues from an open meeting', () => {
    expect(startMeetingPath({ racehubLinked: false, allowedTransitions: ['ENTRIES_CLOSED'], status: 'OPEN' }))
      .toEqual(['ENTRIES_CLOSED', 'IN_PROGRESS']);
  });

  it('continues from a published meeting', () => {
    expect(startMeetingPath({ racehubLinked: false, allowedTransitions: ['OPEN', 'DRAFT'], status: 'PUBLISHED' }))
      .toEqual(['OPEN', 'ENTRIES_CLOSED', 'IN_PROGRESS']);
  });

  it('adds nothing when only the start is left, since the normal button does that', () => {
    expect(startMeetingPath({ racehubLinked: false, allowedTransitions: ['IN_PROGRESS'], status: 'ENTRIES_CLOSED' }))
      .toEqual([]);
  });

  it('leaves a RaceHub meeting to its own button', () => {
    expect(startMeetingPath({ ...base, racehubLinked: true, status: 'DRAFT' })).toEqual([]);
  });

  it('does nothing for a running or finished meeting', () => {
    expect(startMeetingPath({ racehubLinked: false, allowedTransitions: ['COMPLETED'], status: 'IN_PROGRESS' })).toEqual([]);
  });

  it('does nothing when the server does not offer the first step', () => {
    expect(startMeetingPath({ racehubLinked: false, allowedTransitions: [], status: 'DRAFT' })).toEqual([]);
  });
});
