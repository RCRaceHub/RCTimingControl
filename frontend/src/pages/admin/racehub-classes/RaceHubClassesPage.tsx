import { RaceHubClassesPanel } from './RaceHubClassesPanel';
import { RaceHubDayTemplateLinksPanel } from './RaceHubDayTemplateLinksPanel';
import { RaceHubFormatsPanel } from './RaceHubFormatsPanel';
import { useExperimentalSettings } from '@/hooks/admin/useAdminExperimental';

/**
 * Links the club's RaceHub classes and race formats to its own, once. The list and the links are in
 * `RaceHubClassesPanel` and `RaceHubFormatsPanel`; the first-run wizard shows the classes panel too. Shown as the
 * "Classes and formats" tab of the RaceHub page.
 */
export function RaceHubClassesTab() {
  // With the experimental Day planner on, a format picks a day template; otherwise a format template, as before
  const dayPlanner = useExperimentalSettings().data?.dayPlanner === true;
  return (
    <div className="space-y-4">
      <div>
        <p className="text-sm text-muted-foreground max-w-2xl">
          Link each class RaceHub lists for the club to one of your classes, once. Every meeting you import then finds
          its classes through these links. Nothing is matched by name: an import that meets a class with no link
          waits for you.
        </p>
      </div>
      <RaceHubClassesPanel />
      <div className="space-y-2 pt-2">
        <h2 className="text-lg font-semibold">Race formats</h2>
        <p className="text-sm text-muted-foreground max-w-2xl">
          {dayPlanner
            ? 'The organiser picks one race format for each meeting in RaceHub. Link each to one of your day templates, once, and an imported meeting offers it as the event\'s plan. A format you leave unlinked changes nothing: you start the plan by hand.'
            : 'The organiser picks one race format for each meeting in RaceHub. Link each to one of your formats, once, and an imported meeting adds its classes with it. A format you leave unlinked is asked for at import, as before.'}
        </p>
        {dayPlanner ? <RaceHubDayTemplateLinksPanel /> : <RaceHubFormatsPanel />}
      </div>
    </div>
  );
}
