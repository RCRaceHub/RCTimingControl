import { toast } from 'sonner';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { QueryError } from '@/components/QueryError';
import PageLoading from '@/components/PageLoading';
import { useExperimentalSettings, useSaveExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { getApiErrorData } from '@/lib/errors';

/**
 * Switches for features still being tried out (#886). Admin only. With every switch off RCTC is exactly as it was,
 * so a switch can be turned back off at any time to return to the current screens.
 */
export default function ExperimentalPage() {
  const settings = useExperimentalSettings();
  const save = useSaveExperimentalSettings();

  if (settings.isLoading) return <PageLoading />;
  if (settings.isError || !settings.data) {
    return <QueryError variant="page" message="Could not load the experimental settings." onRetry={settings.refetch} />;
  }
  const current = settings.data;

  const setDayPlanner = (dayPlanner: boolean) =>
    save.mutate({ ...current, dayPlanner }, {
      onSuccess: () => toast.success(dayPlanner ? 'Day planner switched on' : 'Day planner switched off'),
      onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not save the experimental settings.'),
    });

  return (
    <div className="space-y-6 max-w-2xl">
      <div>
        <h1 className="text-2xl font-bold">Experimental features</h1>
        <p className="text-muted-foreground">
          Features still being tried out. Switch one off to go back to the current screens; nothing you have already
          recorded is changed by switching.
        </p>
      </div>
      <Card>
        <CardHeader>
          <CardTitle>Day planner</CardTitle>
          <CardDescription>
            Lay out a meeting as a day of practice, qualifying and finals, with rules for each group of classes.
            Switching it on adds a Planner page, opened from an event.
          </CardDescription>
        </CardHeader>
        <CardContent className="flex items-center gap-3">
          <Switch
            id="experimental-day-planner"
            checked={current.dayPlanner}
            disabled={save.isPending}
            onCheckedChange={setDayPlanner}
          />
          <Label htmlFor="experimental-day-planner">{current.dayPlanner ? 'On' : 'Off'}</Label>
        </CardContent>
      </Card>
    </div>
  );
}
