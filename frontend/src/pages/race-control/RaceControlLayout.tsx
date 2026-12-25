import { Suspense, useState } from 'react';
import { Outlet, Link, useParams, useMatches } from 'react-router-dom';
import { Moon, Sun, BookOpen, Flag, Shield, LogOut, ChevronLeft, Dumbbell, HelpCircle, ArrowLeftRight, UserPlus, Printer } from 'lucide-react';
import { useAuth } from '@/hooks/useAuth';
import { DayTimingLine } from '@/components/DayTimingLine';
import { Button } from '@/components/ui/button';
import { Separator } from '@/components/ui/separator';
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
} from '@/components/ui/sheet';
import { useHelp } from '@/context/HelpContext';
import { DecoderStatusBar } from './panels/DecoderStatusBar';
import { LiveFeedStatus } from './panels/LiveFeedStatus';
import { RaceHubStatus } from './panels/RaceHubStatus';
import { FinalLegsScopeSelect } from './panels/FinalLegsScopeSelect';
import { ScrutineeringFlagsPanel } from './panels/ScrutineeringFlagsPanel';
import { ScrutineeringModeSelect } from './panels/ScrutineeringModeSelect';
import { PracticeRankingSelect } from './panels/PracticeRankingSelect';
import { RaceControlErrorBoundary } from '@/components/RaceControlErrorBoundary';
import PageLoading from '@/components/PageLoading';
import { useRaceControlTheme } from '@/hooks/race-control/useRaceControlTheme';
import { BoardsMenu } from '@/components/BoardsMenu';

export default function RaceControlLayout() {
  const { eventId } = useParams<{ eventId: string }>();
  const { user, logout } = useAuth();
  const { helpContent, isOpen, setIsOpen } = useHelp();
  const matches = useMatches();
  const [settingsOpen, setSettingsOpen] = useState(false);
  const rcTheme = useRaceControlTheme();

  const base = `/race-control/event/${eventId}`;
  const isPractice = matches.some((m) => m.pathname.includes('/practice'));
  const isReferee = matches.some((m) => m.pathname.endsWith('/referee'));
  const isWalkIn = matches.some((m) => m.pathname.endsWith('/walk-in'));
  const isTransponders = matches.some((m) => m.pathname.endsWith('/transponders'));
  const isPrint = matches.some((m) => m.pathname.endsWith('/print'));

  function navClass(active: boolean) {
    return `flex items-center gap-1.5 px-3 py-1.5 rounded text-sm transition-colors ${
      active
        ? 'bg-primary text-primary-foreground font-medium'
        : 'text-muted-foreground hover:text-foreground hover:bg-muted'
    }`;
  }

  return (
    <div className="flex flex-col h-screen overflow-hidden bg-background">
      <header className="flex items-center h-12 short:h-10 px-4 border-b bg-card shrink-0 gap-4">
        <Link
          to="/admin/race-control"
          className="flex items-center gap-1 text-muted-foreground hover:text-foreground transition-colors"
         
          aria-label="Back to event select"
          title="Back to event select"
        >
          <ChevronLeft className="h-4 w-4" />
          <span className="text-sm font-semibold">Events</span>
        </Link>

        <nav className="flex items-center gap-1 ml-4">
          <Link to={base} className={navClass(!isReferee && !isPractice && !isTransponders && !isWalkIn && !isPrint)}>
            <Flag className="h-3.5 w-3.5" />
            Cockpit
          </Link>
          <Link to={`${base}/practice`} className={navClass(isPractice)}>
            <Dumbbell className="h-3.5 w-3.5" />
            Practice
          </Link>
          <Link to={`${base}/walk-in`} className={navClass(isWalkIn)}>
            <UserPlus className="h-3.5 w-3.5" />
            Walk-in
          </Link>
          <Link to={`${base}/transponders`} className={navClass(isTransponders)}>
            <ArrowLeftRight className="h-3.5 w-3.5" />
            Transponders
          </Link>
          <Link to={`${base}/print`} className={navClass(isPrint)}>
            <Printer className="h-3.5 w-3.5" />
            Print
          </Link>
          <Link to={`${base}/referee`} className={navClass(isReferee)}>
            <Shield className="h-3.5 w-3.5" />
            Referee
          </Link>
        </nav>

        <div className="ml-auto flex items-center gap-3">
          {eventId && <DayTimingLine eventId={Number(eventId)} className="hidden lg:block" />}
          <BoardsMenu eventId={eventId} />
          <Button
            variant="ghost"
            size="icon-sm"
            onClick={rcTheme.toggle}
            aria-label={rcTheme.theme === 'dark' ? 'Switch to the light theme' : 'Switch to the dark theme'}
            title={rcTheme.theme === 'dark' ? 'Switch to the light theme' : 'Switch to the dark theme'}
          >
            {rcTheme.theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </Button>
          <span className="text-xs text-muted-foreground hidden sm:block">
            {user ? `${user.firstName} ${user.lastName}` : ''}
          </span>
          <Button variant="ghost" size="icon-sm" asChild>
            <a href="/docs" target="_blank" rel="noopener noreferrer" aria-label="Open the docs" title="Open the docs">
              <BookOpen className="h-4 w-4" />
            </a>
          </Button>
          {helpContent && (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label="Open help"
              title="Open help"
              onClick={() => setIsOpen(true)}
            >
              <HelpCircle className="h-4 w-4" />
            </Button>
          )}
          <Button variant="ghost" size="icon-sm" onClick={logout} aria-label="Log out" title="Log out">
            <LogOut className="h-4 w-4" />
          </Button>
        </div>
      </header>

      <Sheet open={isOpen} onOpenChange={setIsOpen}>
        <SheetContent side="right" className="w-96" showCloseButton>
          <SheetHeader>
            <SheetTitle>Help</SheetTitle>
            <SheetDescription>Page guide</SheetDescription>
          </SheetHeader>
          <div className="overflow-y-auto flex-1 px-6 pb-6">
            {helpContent}
          </div>
        </SheetContent>
      </Sheet>

      <Separator />

      <DecoderStatusBar>
        <RaceHubStatus />
        {eventId && <LiveFeedStatus eventId={Number(eventId)} />}
        {eventId && (
          <Button
            variant="ghost"
            size="sm"
            className="h-6 px-2 text-xs"
            aria-expanded={settingsOpen}
            onClick={() => setSettingsOpen((open) => !open)}
          >
            Event settings
          </Button>
        )}
      </DecoderStatusBar>
      {eventId && <ScrutineeringFlagsPanel eventId={Number(eventId)} />}
      {/* Setup choices, kept off the live bar so a stray tap during a race cannot change them (#769) */}
      {eventId && settingsOpen && (
        <div className="flex flex-wrap items-center gap-4 border-b bg-muted/40 px-4 py-2 shrink-0">
          <PracticeRankingSelect eventId={Number(eventId)} />
          <FinalLegsScopeSelect eventId={Number(eventId)} />
          <ScrutineeringModeSelect eventId={Number(eventId)} />
        </div>
      )}

      {/* Page content fills remaining height */}
      <div className="flex-1 overflow-hidden">
        <RaceControlErrorBoundary>
          <Suspense fallback={<PageLoading />}>
            <Outlet />
          </Suspense>
        </RaceControlErrorBoundary>
      </div>
    </div>
  );
}

