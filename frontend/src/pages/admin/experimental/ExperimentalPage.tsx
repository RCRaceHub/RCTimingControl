import { toast } from 'sonner';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { QueryError } from '@/components/QueryError';
import PageLoading from '@/components/PageLoading';
import { useExperimentalSettings, useSaveExperimentalSettings } from '@/hooks/admin/useAdminExperimental';
import { getApiErrorData } from '@/lib/errors';

/**
 * Switches for the features still being tried out (#886). Admin only. The menu shows this page only while at least
 * one feature is in test; with every switch off RCTC is exactly as it was, so a switch can be turned back off at any
 * time to return to the current screens.
 */
export default function ExperimentalPage() {
  const settings = useExperimentalSettings();
  const save = useSaveExperimentalSettings();

  if (settings.isLoading) return <PageLoading />;
  if (settings.isError || !settings.data) {
    return <QueryError variant="page" message="Could not load the experimental settings." onRetry={settings.refetch} />;
  }
  const { features } = settings.data;

  const setFeature = (key: string, label: string, on: boolean) =>
    save.mutate(
      Object.fromEntries(features.map(f => [f.key, f.key === key ? on : f.enabled])),
      {
        onSuccess: () => toast.success(`${label} switched ${on ? 'on' : 'off'}`),
        onError: (error) => toast.error(getApiErrorData(error)?.detail ?? 'Could not save the experimental settings.'),
      },
    );

  return (
    <div className="space-y-6 max-w-2xl">
      <div>
        <h1 className="text-2xl font-bold">Experimental features</h1>
        <p className="text-muted-foreground">
          Features still being tried out. Switch one off to go back to the current screens; nothing you have already
          recorded is changed by switching.
        </p>
      </div>
      {features.length === 0 && (
        <p className="text-sm text-muted-foreground">Nothing is in test right now.</p>
      )}
      {features.map(feature => (
        <Card key={feature.key}>
          <CardHeader>
            <CardTitle>{feature.label}</CardTitle>
            <CardDescription>{feature.description}</CardDescription>
          </CardHeader>
          <CardContent className="flex items-center gap-3">
            <Switch
              id={`experimental-${feature.key}`}
              checked={feature.enabled}
              disabled={save.isPending}
              onCheckedChange={on => setFeature(feature.key, feature.label, on)}
            />
            <Label htmlFor={`experimental-${feature.key}`}>{feature.enabled ? 'On' : 'Off'}</Label>
          </CardContent>
        </Card>
      ))}
    </div>
  );
}
