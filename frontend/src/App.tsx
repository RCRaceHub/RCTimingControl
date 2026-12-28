import { lazy, Suspense, useState } from 'react';
import { createBrowserRouter, RouterProvider, Navigate, Outlet } from 'react-router-dom';
import { QueryProvider } from '@/providers/QueryProvider';
import { AuthProvider } from '@/providers/AuthProvider';
import ProtectedRoute from '@/components/ProtectedRoute';
import { RaceControlErrorBoundary } from '@/components/RaceControlErrorBoundary';
import SetupGuard from '@/pages/setup/SetupGuard';
import LoginPage from '@/pages/auth/LoginPage';
import NotFoundPage from '@/pages/NotFoundPage';
import UnauthorizedPage from '@/pages/UnauthorizedPage';
import { Toaster } from '@/components/ui/sonner';
import { HelpProvider } from '@/context/HelpContext';
import PageLoading from '@/components/PageLoading';
import { PublicTabBar } from '@/components/PublicTabBar';
import { useTimePrecision } from '@/hooks/useBoardSettings';
import { setTimeInHundredths } from '@/lib/format';
// The overlay sits over a live stream, so it loads with the app: a loading spinner would show on air
import OverlayBoard from '@/pages/boards/OverlayBoard';

// Every page but sign-in and the error pages loads on demand, so a board or the overlay doesn't download
// the admin panel and the print guides. The layouts wrap their outlets in Suspense to keep their chrome.
const SetupLayout = lazy(() => import('@/pages/setup/SetupLayout'));
const PrivacyPage = lazy(() => import('@/pages/PrivacyPage'));
const EventSchedulePage = lazy(() => import('@/pages/events/EventSchedulePage'));
const ResultsPage = lazy(() => import('@/pages/results/ResultsPage'));
const AdminPanelLayout = lazy(() => import('@/pages/admin/AdminPanelLayout'));
const EventListPage = lazy(() => import('@/pages/admin/events/EventListPage'));
const EventDetailPage = lazy(() => import('@/pages/admin/events/EventDetailPage'));
const DayPlannerPage = lazy(() => import('@/pages/admin/events/DayPlannerPage'));
const ChampionshipListPage = lazy(() => import('@/pages/admin/championships/ChampionshipListPage'));
const ChampionshipDetailPage = lazy(() => import('@/pages/admin/championships/ChampionshipDetailPage'));
const ClubProfilePage = lazy(() => import('@/pages/admin/club/ClubProfilePage'));
const AdminAudioSettingsPage = lazy(() => import('@/pages/admin/club/AdminAudioSettingsPage'));
const AudioOutputPage = lazy(() => import('@/pages/audio/AudioOutputPage'));
const OfficialsPage = lazy(() => import('@/pages/admin/officials/OfficialsPage'));
const AuditLogPage = lazy(() => import('@/pages/admin/audit/AuditLogPage'));
const DayTemplatesPage = lazy(() => import('@/pages/admin/day-templates/DayTemplatesPage'));
const ExperimentalPage = lazy(() => import('@/pages/admin/experimental/ExperimentalPage'));
const DisplaysPage = lazy(() => import('@/pages/admin/displays/DisplaysPage'));
const RacingSetupPage = lazy(() => import('@/pages/admin/racing-setup/RacingSetupPage'));
const RaceControlSelectPage = lazy(() => import('@/pages/admin/race-control/RaceControlSelectPage'));
const DecoderSettingsPage = lazy(() => import('@/pages/admin/decoder/DecoderSettingsPage'));
const PrintPage = lazy(() => import('@/pages/admin/PrintPage'));
const BackupsPage = lazy(() => import('@/pages/admin/backups/BackupsPage'));
const ApiTokensPage = lazy(() => import('@/pages/admin/api-tokens/ApiTokensPage'));
const ResultsExportsPage = lazy(() => import('@/pages/admin/results-exports/ResultsExportsPage'));
const CompetitorsPage = lazy(() => import('@/pages/admin/competitors/CompetitorsPage'));
const WalkInPage = lazy(() => import('@/pages/race-control/walk-in/WalkInPage'));
const TransponderPage = lazy(() => import('@/pages/race-control/transponders/TransponderPage'));
const RaceControlLayout = lazy(() => import('@/pages/race-control/RaceControlLayout'));
const CockpitPage = lazy(() => import('@/pages/race-control/CockpitPage'));
const ScrutineerPage = lazy(() => import('@/pages/scrutineering/ScrutineerPage'));
const RefereePage = lazy(() => import('@/pages/race-control/RefereePage'));
const LapReviewPage = lazy(() => import('@/pages/race-control/LapReviewPage'));
const HandCountPage = lazy(() => import('@/pages/race-control/HandCountPage'));
const PrintResultsPage = lazy(() => import('@/pages/race-control/PrintResultsPage'));
const PrintCentrePage = lazy(() => import('@/pages/race-control/print/PrintCentrePage'));
const PrintEventResultsPage = lazy(() => import('@/pages/race-control/print/PrintEventResultsPage'));
const PracticeSessionPage = lazy(() =>
  import('@/pages/race-control/PracticeSessionPage').then(m => ({ default: m.PracticeSessionPage })),
);
const PracticeLandingPage = lazy(() =>
  import('@/pages/race-control/PracticeLandingPage').then(m => ({ default: m.PracticeLandingPage })),
);
const PracticeDayPage = lazy(() =>
  import('@/pages/race-control/PracticeDayPage').then(m => ({ default: m.PracticeDayPage })),
);
const PrintPracticeResultsPage = lazy(() => import('@/pages/race-control/PrintPracticeResultsPage'));
const PublicResultsPage = lazy(() => import('@/pages/results/PublicResultsPage'));
const PublicChampionshipPage = lazy(() => import('@/pages/championships/PublicChampionshipPage'));
const MeetingGuidePage = lazy(() => import('@/pages/print/MeetingGuidePage'));
const AdminGuidePage = lazy(() => import('@/pages/print/AdminGuidePage'));
const DocsLayout = lazy(() => import('@/pages/docs/DocsLayout'));
const DocPage = lazy(() => import('@/pages/docs/DocPage'));
const DocsIndexRedirect = lazy(() => import('@/pages/docs/DocPage').then(m => ({ default: m.DocsIndexRedirect })));
const HomePage = lazy(() => import('@/pages/HomePage'));
const AboutPage = lazy(() => import('@/pages/AboutPage'));
const NowNextBoard = lazy(() => import('@/pages/boards/NowNextBoard'));
const ResultsBoard = lazy(() => import('@/pages/boards/ResultsBoard'));
const LiveRaceBoard = lazy(() => import('@/pages/boards/LiveRaceBoard'));
const LiveTopBoard = lazy(() => import('@/pages/boards/LiveTopBoard'));
const ScrutineeringBoard = lazy(() => import('@/pages/boards/ScrutineeringBoard'));
const SponsorsBoard = lazy(() => import('@/pages/boards/SponsorsBoard'));
const BoardViewPage = lazy(() => import('@/pages/boards/BoardViewPage'));
const ListenPage = lazy(() => import('@/pages/ListenPage'));
const PublicPracticePage = lazy(() => import('@/pages/PublicPracticePage'));

function RootLayout() {
  // Times are shown to hundredths or thousandths of a second as the club chooses. The page waits for the answer
  // (a failed read counts as thousandths) so no screen draws its times twice. The choice read first keys the page; a
  // later change by another admin applies to times drawn from then on, and to every page on its next load, rather
  // than remounting race control mid-race.
  const { ready, hundredths } = useTimePrecision();
  setTimeInHundredths(hundredths);
  const [firstChoice, setFirstChoice] = useState<boolean | null>(null);
  if (ready && firstChoice === null) setFirstChoice(hundredths);
  if (!ready) return <PageLoading />;
  return (
    <AuthProvider>
      <HelpProvider>
        <SetupGuard>
          <Suspense key={String(firstChoice)} fallback={<PageLoading />}>
            <Outlet />
          </Suspense>
          <PublicTabBar />
        </SetupGuard>
      </HelpProvider>
      <Toaster />
    </AuthProvider>
  );
}

const router = createBrowserRouter([
  {
    element: <RootLayout />,
    children: [
      { path: '/', element: <HomePage /> },
      { path: '/login', element: <LoginPage /> },
      {
        path: '/scrutineering',
        element: (
          <ProtectedRoute roles={['ADMIN', 'RACE_DIRECTOR', 'REFEREE', 'SCRUTINEER']}>
            <ScrutineerPage />
          </ProtectedRoute>
        ),
      },
      {
        path: '/admin',
        element: (
          <ProtectedRoute roles={['ADMIN', 'RACE_DIRECTOR', 'REFEREE']}>
            <AdminPanelLayout />
          </ProtectedRoute>
        ),
        children: [
          { index: true, element: <Navigate to="/admin/events" replace /> },
          { path: 'events', element: <EventListPage /> },
          { path: 'events/:id', element: <EventDetailPage /> },
          { path: 'events/:id/planner', element: <DayPlannerPage /> },
          // Only an admin can change these, so only an admin opens them (#132). Everyone can still read the data through the API and the public pages.
          // Championships stay open to every official: a referee records a DQ there. Only an admin can change the rest of a championship.
          { path: 'championships', element: <ChampionshipListPage /> },
          { path: 'championships/:id', element: <ChampionshipDetailPage /> },
          { path: 'club', element: <ProtectedRoute roles={['ADMIN']}><ClubProfilePage /></ProtectedRoute> },
          { path: 'audit', element: <ProtectedRoute roles={['ADMIN']}><AuditLogPage /></ProtectedRoute> },
          { path: 'day-templates', element: <DayTemplatesPage /> },
          { path: 'experimental', element: <ProtectedRoute roles={['ADMIN']}><ExperimentalPage /></ProtectedRoute> },
          { path: 'racing-setup', element: <ProtectedRoute roles={['ADMIN']}><RacingSetupPage /></ProtectedRoute> },
          { path: 'tracks', element: <Navigate to="/admin/racing-setup?tab=tracks" replace /> },
          { path: 'classes', element: <Navigate to="/admin/racing-setup?tab=classes" replace /> },
          { path: 'formats', element: <Navigate to="/admin/racing-setup?tab=formats" replace /> },
          { path: 'scoring-systems', element: <Navigate to="/admin/racing-setup?tab=scoring" replace /> },
          { path: 'racehub-classes', element: <Navigate to="/admin/racehub?tab=classes" replace /> },
          { path: 'results-exports', element: <Navigate to="/admin/racehub" replace /> },
          { path: 'race-control', element: <RaceControlSelectPage /> },
          { path: 'decoder', element: <ProtectedRoute roles={['ADMIN']}><DecoderSettingsPage /></ProtectedRoute> },
          { path: 'print', element: <PrintPage /> },
          { path: 'backups', element: <ProtectedRoute roles={['ADMIN']}><BackupsPage /></ProtectedRoute> },
          { path: 'api-tokens', element: <ProtectedRoute roles={['ADMIN']}><ApiTokensPage /></ProtectedRoute> },
          { path: 'racehub', element: <ProtectedRoute roles={['ADMIN']}><ResultsExportsPage /></ProtectedRoute> },
          { path: 'officials', element: <ProtectedRoute roles={['ADMIN']}><OfficialsPage /></ProtectedRoute> },
          { path: 'audio', element: <ProtectedRoute roles={['ADMIN', 'RACE_DIRECTOR']}><AdminAudioSettingsPage /></ProtectedRoute> },
          { path: 'displays', element: <ProtectedRoute roles={['ADMIN', 'RACE_DIRECTOR']}><DisplaysPage /></ProtectedRoute> },
          { path: 'board-views', element: <Navigate to="/admin/displays?tab=views" replace /> },
          { path: 'screens', element: <Navigate to="/admin/displays?tab=screens" replace /> },
          { path: 'overlay-designer', element: <Navigate to="/admin/displays?tab=overlay" replace /> },
          { path: 'competitors', element: <CompetitorsPage /> },
        ],
      },
      {
        path: '/race-control/event/:eventId',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'REFEREE', 'ADMIN']}>
            <RaceControlLayout />
          </ProtectedRoute>
        ),
        children: [
          { index: true, element: <CockpitPage /> },
          { path: 'practice', element: <PracticeLandingPage /> },
          { path: 'walk-in', element: <WalkInPage /> },
          { path: 'transponders', element: <TransponderPage /> },
          { path: 'referee', element: <RefereePage /> },
          { path: 'results/:raceId', element: <PrintResultsPage /> },
          { path: 'lap-review/:raceId', element: <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}><LapReviewPage /></ProtectedRoute> },
          { path: 'hand-count/:raceId', element: <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}><HandCountPage /></ProtectedRoute> },
          { path: 'print', element: <PrintCentrePage /> },
        ],
      },
      {
        path: '/audio-output/:outputId',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'REFEREE', 'ADMIN']}>
            <AudioOutputPage />
          </ProtectedRoute>
        ),
      },
      {
        path: '/race-control/print/event/:eventId',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'REFEREE', 'ADMIN']}>
            <PrintEventResultsPage />
          </ProtectedRoute>
        ),
      },
      {
        path: '/race-control/practice',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}>
            <RaceControlErrorBoundary>
              <PracticeLandingPage />
            </RaceControlErrorBoundary>
          </ProtectedRoute>
        ),
      },
      {
        path: '/race-control/practice/day',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}>
            <RaceControlErrorBoundary>
              <PracticeDayPage />
            </RaceControlErrorBoundary>
          </ProtectedRoute>
        ),
      },
      {
        path: '/race-control/practice/:sessionId',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}>
            <RaceControlErrorBoundary>
              <PracticeSessionPage />
            </RaceControlErrorBoundary>
          </ProtectedRoute>
        ),
      },
      {
        path: '/race-control/practice/:sessionId/print',
        element: (
          <ProtectedRoute roles={['RACE_DIRECTOR', 'ADMIN']}>
            <PrintPracticeResultsPage />
          </ProtectedRoute>
        ),
      },
      { path: '/setup', element: <SetupLayout /> },
      { path: '/events', element: <EventSchedulePage /> },
      { path: '/results', element: <ResultsPage /> },
      { path: '/results/:raceId', element: <PublicResultsPage /> },
      { path: '/championships/:id', element: <PublicChampionshipPage /> },
      { path: '/print/meeting-guide', element: <MeetingGuidePage /> },
      { path: '/print/admin-guide', element: <AdminGuidePage /> },
      {
        path: '/docs',
        element: <DocsLayout />,
        children: [
          { index: true, element: <DocsIndexRedirect /> },
          { path: ':slug', element: <DocPage /> },
        ],
      },
      { path: '/about', element: <AboutPage /> },
      { path: '/privacy', element: <PrivacyPage /> },
      { path: '/boards/now-next', element: <NowNextBoard /> },
      { path: '/boards/results', element: <ResultsBoard /> },
      { path: '/boards/live-race', element: <LiveRaceBoard /> },
      { path: '/boards/top', element: <LiveTopBoard /> },
      { path: '/boards/scrutineering', element: <ScrutineeringBoard /> },
      { path: '/boards/sponsors', element: <SponsorsBoard /> },
      { path: '/boards/view/:slug', element: <BoardViewPage /> },
      { path: '/boards/overlay', element: <OverlayBoard /> },
      { path: '/listen', element: <ListenPage /> },
      { path: '/practice', element: <PublicPracticePage /> },
      { path: '/unauthorized', element: <UnauthorizedPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]);

export default function App() {
  return (
    <QueryProvider>
      <RouterProvider router={router} />
    </QueryProvider>
  );
}
