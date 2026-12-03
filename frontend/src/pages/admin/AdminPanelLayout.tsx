import { Suspense, useState } from 'react';
import { Outlet, NavLink, useMatch } from 'react-router-dom';
import {
  Calendar,
  Trophy,
  Building2,
  LogOut,
  Menu,
  Flag,
  Radio,
  ScrollText,
  Volume2,
  Users,
  Wand2,
  HelpCircle,
  DatabaseBackup,
  CloudUpload,
  UserCog,
  BookOpen,
  Tv,
  Tag,
  Timer,
  FlaskConical,
  CalendarClock,
  Printer,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { useAuth } from '@/hooks/useAuth';
import VersionFooter from '@/components/layout/VersionFooter';
import { Button } from '@/components/ui/button';
import { Separator } from '@/components/ui/separator';
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetDescription } from '@/components/ui/sheet';
import { useHelp } from '@/context/HelpContext';
import { BoardsMenu } from '@/components/BoardsMenu';
import { HelpSidebarButton } from '@/components/HelpSidebarButton';
import PageLoading from '@/components/PageLoading';
import { useRoles } from '@/hooks/useRoles';
import { useExperimentFlag, useExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { useUnlinkedRaceHubClassCount } from '@/hooks/admin/useRaceHubClasses';

interface NavEntry {
  to: string;
  label: string;
  Icon: LucideIcon;
  /** Shown to admins only: only an admin can change what it opens (#132). */
  adminOnly?: boolean;
  /** Hidden from a referee, for pages only an admin or a race director can use. */
  runEventOnly?: boolean;
  /** Shown only while a feature is in test behind an experimental switch (#886). */
  whenExperiments?: boolean;
}

const eventsGroup: NavEntry[] = [
  { to: '/admin/events', label: 'Events', Icon: Calendar },
  { to: '/admin/championships', label: 'Championships', Icon: Trophy },
];

const operationsGroup: NavEntry[] = [
  { to: '/admin/race-control', label: 'Race control', Icon: Flag },
  { to: '/race-control/practice', label: 'Practice', Icon: Timer, runEventOnly: true },
  { to: '/admin/competitors', label: 'Competitors', Icon: Users },
  { to: '/setup', label: 'Setup wizard', Icon: Wand2 },
];

// Decoder settings, backups and results sent to RaceHub are admin-only, so these items are shown only to ADMIN users.
const adminOnlyOperations: NavEntry[] = [
  { to: '/admin/decoder', label: 'Decoder', Icon: Radio },
  { to: '/admin/backups', label: 'Backups', Icon: DatabaseBackup },
  { to: '/admin/racehub', label: 'RaceHub', Icon: CloudUpload },
  { to: '/admin/officials', label: 'Officials', Icon: UserCog },
  { to: '/admin/audit', label: 'Audit log', Icon: ScrollText },
  { to: '/admin/experimental', label: 'Experimental', Icon: FlaskConical, whenExperiments: true },
];

const configGroup: NavEntry[] = [
  { to: '/admin/racing-setup', label: 'Racing setup', Icon: Tag, adminOnly: true },
  { to: '/admin/club', label: 'Club profile', Icon: Building2, adminOnly: true },
  { to: '/admin/audio', label: 'Audio settings', Icon: Volume2, runEventOnly: true },
  { to: '/admin/displays', label: 'Displays', Icon: Tv, runEventOnly: true },
];

/**
 * The menu in four groups (experimental switch menuGroups): race-day jobs together, then people, setup and the
 * system, so every entry fits a laptop screen. The same entries and the same role rules as the three-group menu.
 */
const groupedMenu: { title: string; entries: NavEntry[] }[] = [
  {
    title: 'Meeting',
    entries: [
      { to: '/admin/events', label: 'Events', Icon: Calendar },
      { to: '/admin/day-templates', label: 'Day templates', Icon: CalendarClock },
      { to: '/admin/race-control', label: 'Race control', Icon: Flag },
      { to: '/race-control/practice', label: 'Practice', Icon: Timer, runEventOnly: true },
      { to: '/admin/championships', label: 'Championships', Icon: Trophy },
      { to: '/admin/racehub', label: 'RaceHub', Icon: CloudUpload, adminOnly: true },
    ],
  },
  {
    title: 'People',
    entries: [
      { to: '/admin/competitors', label: 'Competitors', Icon: Users },
      { to: '/admin/officials', label: 'Officials', Icon: UserCog, adminOnly: true },
    ],
  },
  {
    title: 'Setup',
    entries: [
      { to: '/setup', label: 'Setup wizard', Icon: Wand2 },
      { to: '/admin/racing-setup', label: 'Racing setup', Icon: Tag, adminOnly: true },
      { to: '/admin/club', label: 'Club profile', Icon: Building2, adminOnly: true },
    ],
  },
  {
    title: 'System',
    entries: [
      { to: '/admin/decoder', label: 'Decoder', Icon: Radio, adminOnly: true },
      { to: '/admin/audio', label: 'Audio settings', Icon: Volume2, runEventOnly: true },
      { to: '/admin/displays', label: 'Displays', Icon: Tv, runEventOnly: true },
      { to: '/admin/backups', label: 'Backups', Icon: DatabaseBackup, adminOnly: true },
      { to: '/admin/audit', label: 'Audit log', Icon: ScrollText, adminOnly: true },
      { to: '/admin/experimental', label: 'Experimental', Icon: FlaskConical, adminOnly: true, whenExperiments: true },
    ],
  },
];

/** The entries this official is allowed to open. */
function visibleTo(entries: NavEntry[], isAdmin: boolean, canRunEvent = isAdmin): NavEntry[] {
  return entries.filter(entry => (isAdmin || !entry.adminOnly) && (canRunEvent || !entry.runEventOnly));
}

function NavItem({
  to,
  label,
  Icon,
  onClick,
  badge,
}: {
  to: string;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
  onClick?: () => void;
  badge?: React.ReactNode;
}) {
  return (
    <NavLink
      to={to}
      end={to === '/admin'}
      onClick={onClick}
      className={({ isActive }) =>
        `flex items-center gap-3 px-3 py-2 rounded-lg text-sm transition-colors ${
          isActive
            ? 'bg-primary/10 text-primary font-semibold border-l-[3px] border-primary pl-[calc(0.75rem-3px)]'
            : 'text-muted-foreground hover:text-foreground hover:bg-muted'
        }`
      }
    >
      <Icon className="h-4 w-4 shrink-0" />
      {label}
      {badge}
    </NavLink>
  );
}

/** "3 unlinked" next to the RaceHub Classes entry while RaceHub lists classes that have no link yet. */
function UnlinkedClassesBadge() {
  const { data: count = 0 } = useUnlinkedRaceHubClassCount();
  if (count === 0) return null;
  return (
    <span className="ml-auto rounded-full bg-warning/15 px-2 py-0.5 text-xs font-medium text-warning">
      {count} unlinked
    </span>
  );
}

// Used by both the desktop sidebar and the mobile sheet
function SidebarContent({ onNavClick }: { onNavClick?: () => void }) {
  const { user, logout } = useAuth();
  const { isAdmin, canRunEvent } = useRoles();
  const eventId = useMatch('/admin/events/:id/*')?.params.id;
  const printPage = useExperimentFlag('printPage');
  const menuGroups = useExperimentFlag('menuGroups');
  // The Experimental entry shows only while at least one feature is in test (#886)
  const hasExperiments = (useExperimentalSettings().data?.features.length ?? 0) > 0;

  return (
    <div className="flex flex-col h-full">
      <div className="px-4 py-5">
        <span className="font-semibold text-base">RC Timing — Admin</span>
      </div>
      <Separator />

      <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-1">
        {menuGroups ? (
          groupedMenu.map(group => (
            <div key={group.title} className="space-y-1 pb-2">
              <p className="px-3 mb-1 text-xs font-medium text-muted-foreground uppercase tracking-wide">{group.title}</p>
              {visibleTo(group.entries, isAdmin, canRunEvent)
                .filter(entry => !entry.whenExperiments || hasExperiments)
                .map(({ to, label, Icon }) => (
                  <NavItem key={to} to={to} label={label} Icon={Icon} onClick={onNavClick}
                    badge={to === '/admin/racehub' ? <UnlinkedClassesBadge /> : undefined} />
                ))}
              {group.title === 'Meeting' && printPage && (
                <NavItem to="/admin/print" label="Print" Icon={Printer} onClick={onNavClick} />
              )}
            </div>
          ))
        ) : (
          <>
            <p className="px-3 mb-1 text-xs font-medium text-muted-foreground uppercase tracking-wide">
              Events &amp; Competitions
            </p>
            {visibleTo(eventsGroup, isAdmin).map(({ to, label, Icon }) => (
              <NavItem key={to} to={to} label={label} Icon={Icon} onClick={onNavClick} />
            ))}
            <NavItem to="/admin/day-templates" label="Day templates" Icon={CalendarClock} onClick={onNavClick} />

            <div className="pt-4">
              <Separator />
            </div>

            <p className="px-3 pt-4 mb-1 text-xs font-medium text-muted-foreground uppercase tracking-wide">
              Operations
            </p>
            {visibleTo(operationsGroup, isAdmin, canRunEvent).map(({ to, label, Icon }) => (
              <NavItem key={to} to={to} label={label} Icon={Icon} onClick={onNavClick} />
            ))}
            {printPage && <NavItem to="/admin/print" label="Print" Icon={Printer} onClick={onNavClick} />}
            {isAdmin &&
              adminOnlyOperations
                // Always listed: a standalone club opens the page to see how to connect
                .filter(entry => !entry.whenExperiments || hasExperiments)
                .map(({ to, label, Icon }) => (
                  <NavItem
                    key={to}
                    to={to}
                    label={label}
                    Icon={Icon}
                    onClick={onNavClick}
                    badge={to === '/admin/racehub' ? <UnlinkedClassesBadge /> : undefined}
                  />
                ))}

            <div className="pt-4">
              <Separator />
            </div>

            <p className="px-3 pt-4 mb-1 text-xs font-medium text-muted-foreground uppercase tracking-wide">
              Configuration
            </p>
            {visibleTo(configGroup, isAdmin, canRunEvent).map(({ to, label, Icon }) => (
              <NavItem
                key={to}
                to={to}
                label={label}
                Icon={Icon}
                onClick={onNavClick}
              />
            ))}
          </>
        )}
      </nav>

      <Separator />

      <div className="px-3 pt-3 space-y-1">
        <a
          href="/docs"
          target="_blank"
          rel="noopener noreferrer"
          className="flex items-center gap-3 px-3 py-2 rounded-lg text-sm text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
        >
          <BookOpen className="h-4 w-4 shrink-0" />
          Docs
        </a>
        <BoardsMenu side="right" eventId={eventId} />
        <HelpSidebarButton onOpen={onNavClick} />
      </div>

      <div className="px-4 py-4 flex items-center justify-between">
        <div className="min-w-0">
          <p className="text-sm font-medium truncate">
            {user ? `${user.firstName} ${user.lastName}` : 'Admin'}
          </p>
          <p className="text-xs text-muted-foreground truncate">{user?.email}</p>
        </div>
        <Button
          variant="ghost"
          size="icon-sm"
          onClick={logout}
          aria-label="Log out"
          className="shrink-0"
        >
          <LogOut className="h-4 w-4" />
        </Button>
      </div>
    </div>
  );
}

export default function AdminPanelLayout() {
  const [sheetOpen, setSheetOpen] = useState(false);
  const { helpContent, isOpen, setIsOpen } = useHelp();
  const { isAdmin, canRunEvent } = useRoles();

  return (
    <div className="min-h-screen bg-background">
      {/* Desktop: fixed left sidebar */}
      <aside className="hidden md:flex fixed inset-y-0 left-0 w-60 border-r bg-card flex-col z-10">
        <SidebarContent />
      </aside>

      {/* Mobile: top bar with hamburger */}
      <header className="md:hidden flex items-center border-b h-14 px-4 sticky top-0 bg-background z-10">
        <Button
          variant="ghost"
          size="icon-sm"
          onClick={() => setSheetOpen(true)}
          aria-label="Open navigation"
        >
          <Menu className="h-5 w-5" />
        </Button>
        <span className="ml-3 font-semibold text-sm">RC Timing — Admin</span>
        {helpContent && (
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label="Open help"
            title="Open help"
            onClick={() => setIsOpen(true)}
            className="ml-auto"
          >
            <HelpCircle className="h-4 w-4" />
          </Button>
        )}
      </header>

      {/* Mobile: Sheet drawer */}
      <Sheet open={sheetOpen} onOpenChange={setSheetOpen}>
        <SheetContent side="left" showCloseButton className="w-72 p-0">
          <SheetHeader className="sr-only">
            <SheetTitle>Navigation</SheetTitle>
          </SheetHeader>
          <SidebarContent onNavClick={() => setSheetOpen(false)} />
        </SheetContent>
      </Sheet>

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

      <main className="md:pl-60">
        <div className="px-6 pt-6 pb-10 min-h-screen">
          <Suspense fallback={<PageLoading />}>
            <Outlet />
          </Suspense>
          <VersionFooter />
        </div>
      </main>

      <nav className="fixed bottom-0 inset-x-0 flex md:hidden border-t bg-background z-10 h-14">
        {visibleTo([...eventsGroup, ...operationsGroup, ...configGroup], isAdmin, canRunEvent).slice(0, 5).map(({ to, label, Icon }) => (
          <NavLink
            key={to}
            to={to}
            end={false}
            aria-label={label}
            className={({ isActive }) =>
              `flex-1 flex flex-col items-center justify-center py-2 text-xs gap-1 ${
                isActive ? 'text-primary' : 'text-muted-foreground'
              }`
            }
          >
            {({ isActive }) => (
              <>
                <Icon className="h-5 w-5" aria-hidden="true" />
                <span aria-current={isActive ? 'page' : undefined}>{label}</span>
              </>
            )}
          </NavLink>
        ))}
      </nav>
    </div>
  );
}
