import { Link, Navigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Loader2 } from 'lucide-react';
import AuthLayout from '@/components/layout/AuthLayout';
import { Button } from '@/components/ui/button';
import { useAuth } from '@/hooks/useAuth';
import { publicQueryKeys } from '@/hooks/publicQueryKeys';
import { getPublicExperiments } from '@/lib/raceControlApi';
import { getNowNext } from '@/lib/boardsApi';

/**
 * What the address with no page after it shows. With the {@code landingChooser} experimental switch off, or while
 * its answer cannot be read, it goes to the sign-in page as it always did, and so does a signed-in official. With
 * the switch on, anyone else gets two buttons: the schedule for spectators and the sign-in for staff.
 */
export default function HomePage() {
  const { user, isLoading } = useAuth();
  const { data, isPending } = useQuery({
    queryKey: publicQueryKeys.experimental(),
    queryFn: getPublicExperiments,
    staleTime: 60_000,
    retry: false,
  });
  const chooser = data?.on.includes('landingChooser') === true && !user;

  if (isLoading || isPending) {
    return (
      <div className="flex min-h-screen items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-primary" />
      </div>
    );
  }
  if (!chooser) return <Navigate to="/login" replace />;
  return <Chooser />;
}

function Chooser() {
  // Only asked once the chooser shows, and quietly: a failed read just means no Live now link
  const { data: nowNext } = useQuery({
    queryKey: publicQueryKeys.boards.nowNext(null),
    queryFn: () => getNowNext(null),
    refetchInterval: 15_000,
    retry: false,
  });
  const live = nowNext?.currentRace ?? null;

  return (
    <AuthLayout title="Welcome" subtitle="What would you like to do?">
      <div className="flex flex-col gap-3">
        <Button asChild size="lg" data-testid="home-spectator">
          <Link to="/events">Spectator: see the schedule and results</Link>
        </Button>
        <Button asChild size="lg" variant="outline" data-testid="home-staff">
          <Link to="/login">Staff sign in</Link>
        </Button>
        {live && (
          <Link to="/boards/live-race" className="text-center text-sm text-success hover:underline" data-testid="home-live">
            Live now: {live.label}
          </Link>
        )}
      </div>
    </AuthLayout>
  );
}
