export const adminQueryKeys = {
  all: ['admin'] as const,
  scrutineering: {
    events: () => ['scrutineering', 'events'] as const,
    openRaces: (eventId: number) => ['scrutineering', 'events', eventId, 'open-races'] as const,
    postRace: (eventId: number) => ['scrutineering', 'events', eventId, 'post-race'] as const,
    flags: (eventId: number) => ['scrutineering', 'events', eventId, 'flags'] as const,
    template: (racingClassId: number) => ['scrutineering', 'template', racingClassId] as const,
    mode: (eventId: number) => ['scrutineering', 'mode', eventId] as const,
    hold: (raceId: number) => ['scrutineering', 'hold', raceId] as const,
  },
  events: {
    all: () => ['admin', 'events'] as const,
    detail: (id: number) => ['admin', 'events', id] as const,
    roundDefaults: (id: number) => ['admin', 'events', id, 'round-defaults'] as const,
    entriesForClass: (eventId: number, classId: number) =>
      ['admin', 'events', eventId, 'classes', classId, 'entries'] as const,
    racehubClassMappings: (eventId: number) =>
      ['admin', 'events', eventId, 'racehub-class-mappings'] as const,
    entryFeeds: () => ['admin', 'entry-feeds'] as const,
    entryFeed: (eventId: number) => ['admin', 'events', eventId, 'entry-feed'] as const,
    sponsors: (eventId: number) => ['admin', 'events', eventId, 'sponsors'] as const,
  },
  racehub: {
    events: (query?: object) =>
      (query ? ['admin', 'racehub', 'events', query] : ['admin', 'racehub', 'events']) as readonly unknown[],
    classes: () => ['admin', 'racehub', 'classes'] as const,
    formats: () => ['admin', 'racehub', 'formats'] as const,
    dayTemplateLinks: () => ['admin', 'racehub', 'day-template-links'] as const,
  },
  entries: {
    history: (entryId: number) => ['admin', 'entries', entryId, 'history'] as const,
  },
  championships: {
    all: () => ['admin', 'championships'] as const,
    detail: (id: number) => ['admin', 'championships', id] as const,
    standings: (id: number) => ['admin', 'championships', id, 'standings'] as const,
    exclusions: (id: number) => ['admin', 'championships', id, 'exclusions'] as const,
  },
  club: {
    profile: () => ['admin', 'club', 'profile'] as const,
    privacyNotice: () => ['admin', 'club', 'privacy-notice'] as const,
    liveTimingSettings: () => ['admin', 'club', 'live-timing-settings'] as const,
    tls: () => ['admin', 'club', 'tls'] as const,
  },
  boardViews: {
    all: () => ['admin', 'board-views'] as const,
  },
  screens: {
    all: () => ['admin', 'screens'] as const,
    playlists: () => ['admin', 'screens', 'playlists'] as const,
    boardPages: () => ['admin', 'screens', 'board-pages'] as const,
    messageSettings: () => ['admin', 'screens', 'message-settings'] as const,
  },
  tracks: {
    all: () => ['admin', 'tracks'] as const,
  },
  splitDecoders: {
    all: () => ['admin', 'split-decoders'] as const,
  },
  formats: {
    all: () => ['admin', 'formats'] as const,
    defaults: () => ['admin', 'formats', 'defaults'] as const,
    usage: (id: number) => ['admin', 'formats', id, 'usage'] as const,
  },
  scoringSystems: {
    all: () => ['admin', 'scoring-systems'] as const,
    ofKind: (kind: 'RACE' | 'CHAMPIONSHIP') => ['admin', 'scoring-systems', kind] as const,
    everyKind: () => ['admin', 'scoring-systems', 'all'] as const,
  },
  overlayThemes: {
    all: () => ['admin', 'overlay-themes'] as const,
    sponsors: (themeId: number) => ['admin', 'overlay-themes', themeId, 'sponsors'] as const,
  },
  racingClasses: {
    all: () => ['admin', 'racing-classes'] as const,
  },
  competitors: {
    all: () => ['admin', 'competitors'] as const,
    possibleDuplicates: () => ['admin', 'competitors', 'possible-duplicates'] as const,
    changes: (id: number) => ['admin', 'competitors', 'changes', id] as const,
    transponders: (id: number) => ['admin', 'competitors', 'transponders', id] as const,
    mergePreview: (keepId: number, duplicateId: number) =>
      ['admin', 'competitors', 'merge-preview', keepId, duplicateId] as const,
  },
  audit: {
    page: (filter: object, page: number) => ['admin', 'audit', filter, page] as const,
  },
  dayTemplates: {
    all: () => ['admin', 'day-templates'] as const,
  },
  dayPlan: {
    defaults: () => ['admin', 'day-plan-defaults'] as const,
    forEvent: (eventId: number) => ['admin', 'events', eventId, 'day-plan'] as const,
  },
  experimental: {
    settings: () => ['admin', 'experimental'] as const,
  },
  retention: {
    policy: () => ['admin', 'retention'] as const,
  },
  backups: {
    all: () => ['admin', 'backups'] as const,
  },
  apiTokens: {
    all: () => ['admin', 'api-tokens'] as const,
  },
  resultsExports: {
    all: () => ['admin', 'results-exports'] as const,
  },
  officials: {
    all: () => ['admin', 'officials'] as const,
    changes: () => ['admin', 'officials', 'changes'] as const,
  },
  voices: () => ['admin', 'voices'] as const,
  spokenAbbreviations: () => ['admin', 'spoken-abbreviations'] as const,
};
