// A tab bar along the bottom of a phone for the spectator pages (experimental switch phoneNav), so a spectator can
// move between the schedule, the results and the live race without going back.
import { Link, useLocation } from 'react-router-dom';
import { CalendarDays, Radio, Timer, Trophy } from 'lucide-react';

import { cn } from '@/lib/utils';
import { usePublicExperimentFlag } from '@/hooks/usePublicExperimentFlag';

const TABS = [
  { to: '/events', label: 'Schedule', Icon: CalendarDays, active: (p: string) => p.startsWith('/events') },
  { to: '/results', label: 'Results', Icon: Trophy, active: (p: string) => p.startsWith('/results') || p.startsWith('/championships') },
  { to: '/boards/live-race', label: 'Live', Icon: Radio, active: (p: string) => p.startsWith('/boards/live-race') },
];

/** Added when the publicPractice switch is on. */
const PRACTICE_TAB = { to: '/practice', label: 'Practice', Icon: Timer, active: (p: string) => p.startsWith('/practice') };

/** Shown only on the schedule, results and standings pages, on phone-width screens. */
export function PublicTabBar() {
  const { pathname } = useLocation();
  // The other boards (the overlay, the kiosk screens) stay clean, and staff pages never ask for the switch
  const onPublicPage = ['/events', '/results', '/championships', '/boards/live-race', '/practice'].some(p => pathname.startsWith(p));
  const enabled = usePublicExperimentFlag('phoneNav', onPublicPage);
  const practiceOn = usePublicExperimentFlag('publicPractice', onPublicPage);
  if (!enabled || !onPublicPage) return null;
  const tabs = practiceOn ? [...TABS, PRACTICE_TAB] : TABS;
  return (
    <>
      <div className="h-20 md:hidden print:hidden" aria-hidden="true" />
      <nav aria-label="Spectator pages" className="fixed inset-x-0 bottom-0 z-20 flex border-t bg-background pb-[env(safe-area-inset-bottom)] md:hidden print:hidden">
        {tabs.map(({ to, label, Icon, active }) => (
          <Link key={to} to={to} aria-current={active(pathname) ? 'page' : undefined}
            className={cn('flex flex-1 flex-col items-center gap-0.5 py-2 text-xs',
              active(pathname) ? 'font-semibold text-primary' : 'text-muted-foreground')}>
            <Icon className="h-5 w-5" aria-hidden="true" />
            {label}
          </Link>
        ))}
      </nav>
    </>
  );
}
