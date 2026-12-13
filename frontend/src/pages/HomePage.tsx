import { Link, Navigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Loader2 } from 'lucide-react';
import AuthLayout from '@/components/layout/AuthLayout';
import { Button } from '@/components/ui/button';
import { useAuth } from '@/hooks/useAuth';
import { publicQueryKeys } from '@/hooks/publicQueryKeys';
import { getNowNext } from '@/lib/boardsApi';
import { BOARD_POLL_MS } from '@/pages/boards/boardFormat';

/**
 * What the address with no page after it shows. A signed-in official goes straight to the sign-in page; anyone else
 * gets three buttons: the schedule for spectators, the driver's earpiece page and the sign-in for staff, and a Live
 * now link while a race is running.
 */
export default function HomePage() {
  const { user, isLoading } = useAuth();
  if (isLoading) return <Spinner />;
  if (user) return <Navigate to="/login" replace />;
  return <Chooser />;
}

function Spinner() {
  return (
    <div className="flex min-h-screen items-center justify-center">
      <Loader2 className="h-8 w-8 animate-spin text-primary" />
    </div>
  );
}

/** The chooser's buttons, with the link to the driver's earpiece page (driver voice, #1007). */
function Chooser() {
  // Only asked once the chooser shows, and quietly: a failed read just means no Live now link
  const { data: nowNext } = useQuery({
    queryKey: publicQueryKeys.boards.nowNext(null),
    queryFn: () => getNowNext(null),
    refetchInterval: BOARD_POLL_MS,
    retry: false,
  });
  const live = nowNext?.currentRace ?? null;

  return (
    <AuthLayout title="Welcome" subtitle="What would you like to do?">
      <div className="flex flex-col gap-3">
        <Button asChild size="lg" data-testid="home-spectator">
          <Link to="/events">Spectator</Link>
        </Button>
        <p className="-mt-2 text-center text-xs text-muted-foreground">Schedule, results and live timing</p>
        <Button asChild size="lg" variant="outline" data-testid="home-driver-voice">
          <Link to="/listen">Driver voice</Link>
        </Button>
        <p className="-mt-2 text-center text-xs text-muted-foreground">Hear your laps and gaps in an earpiece</p>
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
