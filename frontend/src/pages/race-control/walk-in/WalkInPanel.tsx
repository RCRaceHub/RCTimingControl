// The walk-in flow shared by race control's walk-in page and the cockpit's walk-in drawer: add a driver who did not
// book through RaceHub. RCTC treats every entrant as present, since check-in is RaceHub's, so a walk-in is simply an
// entry in the class they will race.
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { useAdminEventDetail } from '@/hooks/admin/useAdminEvents';
import { useRacingClasses } from '@/hooks/admin/useAdminEventClasses';
import { useRoles } from '@/hooks/useRoles';
import AddWalkInEntryDialog from '@/pages/admin/events/AddWalkInEntryDialog';
import { AddToHeatCard } from './AddToHeatCard';

/** Class buttons, the walk-in dialog and the put-in-a-heat card for one event, hosted by a page or a drawer. */
export function WalkInPanel({ eventId, showHeading = true }: { eventId: number; showHeading?: boolean }) {
  const { canRunEvent } = useRoles();
  const { data: event, isLoading } = useAdminEventDetail(eventId);
  const { data: racingClasses = [] } = useRacingClasses();
  const [classId, setClassId] = useState<number | null>(null);
  // Walk-ins just saved and waiting to be put in a heat, one per class, placed one at a time
  const [added, setAdded] = useState<{ entryId: number; classId: number }[]>([]);

  const classes = event?.classes ?? [];
  const racingClassName = (eventClassId: number) => {
    const cls = classes.find((c) => c.id === eventClassId);
    return racingClasses.find((rc) => rc.id === cls?.racingClassId)?.name ?? `Class ${eventClassId}`;
  };

  return (
    <div>
        <Card className="p-6">
          {showHeading && (
            <>
              <h1 className="mb-2 text-lg font-semibold">Add a walk-in</h1>
              <p className="mb-4 text-sm text-muted-foreground">
                For a driver who did not book through RaceHub. Choose the class they are racing, then pick the driver
                or type a new name and enter their transponder.
              </p>
            </>
          )}
          {!canRunEvent ? (
            <p className="text-sm text-muted-foreground">Only an admin or race director can add a walk-in.</p>
          ) : isLoading ? (
            <p className="text-sm text-muted-foreground">Loading classes…</p>
          ) : classes.length === 0 ? (
            <p className="text-sm text-muted-foreground">This event has no classes yet.</p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {classes.map((cls) => (
                <Button key={cls.id} variant="outline" onClick={() => setClassId(cls.id)}>
                  {racingClassName(cls.id)}
                </Button>
              ))}
            </div>
          )}
        </Card>
        {added.length > 0 && (
          <div className="mt-4">
            <AddToHeatCard
              key={added[0].entryId}
              eventId={eventId}
              eventClassId={added[0].classId}
              entryId={added[0].entryId}
              classLabel={racingClassName(added[0].classId)}
              onDone={() => setAdded(added.slice(1))}
            />
          </div>
        )}
      {classId !== null && (
        <AddWalkInEntryDialog
          eventId={eventId}
          classId={classId}
          open
          otherClasses={classes
            .filter((c) => c.id !== classId)
            .map((c) => ({ id: c.id, name: racingClassName(c.id) }))}
          onAdded={(more) => setAdded((prev) => [...prev, ...more])}
          onOpenChange={(open) => {
            if (!open) setClassId(null);
          }}
        />
      )}
    </div>
  );
}
