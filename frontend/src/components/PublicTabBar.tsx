// A tab bar along the bottom of a phone for the spectator pages (experimental switch phoneNav), so a spectator can
// move between the schedule, the results and the live race without going back.
import { Link, useLocation } from 'react-router-dom';
import { CalendarDays, Radio, Trophy } from 'lucide-react';

import { cn } from '@/lib/utils';
import { usePublicExperimentFlag } from '@/hooks/usePublicExperimentFlag';

const TABS = [
  { to: '/events', label: 'Schedule', Icon: CalendarDays, active: (p: string) => p.startsWith('/events') },
  { to: '/results', label: 'Results', Icon: Trophy, active: (p: string) => p.startsWith('/results') || p.startsWith('/championships') },
  { to: '/boards/live-race', label: 'Live', Icon: Radio, active: () => false },
];

/** Shown only on the schedule, results and standings pages, on phone-width screens. */
export function PublicTabBar() {
  const enabled = usePublicExperimentFlag('phoneNav');
  const { pathname } = useLocation();
  const onPublicPage = ['/events', '/results', '/championships'].some(p => pathname.startsWith(p));
  if (!enabled || !onPublicPage) return null;
  return (
    <>
      <div className="h-16 md:hidden" aria-hidden="true" />
      <nav aria-label="Spectator pages" className="fixed inset-x-0 bottom-0 z-20 flex border-t bg-background md:hidden">
        {TABS.map(({ to, label, Icon, active }) => (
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
