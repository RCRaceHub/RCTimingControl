// Side drawer on the cockpit for adding a walk-in without leaving the race (experimental switch walkInDrawer). It hosts
// the same flow as the Walk-in page, so the class, driver, transponder and heat are chosen in one place.
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { WalkInPanel } from '../walk-in/WalkInPanel';

interface Props {
  eventId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export function WalkInDrawer({ eventId, open, onOpenChange }: Props) {
  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="overflow-y-auto sm:max-w-md">
        <SheetHeader>
          <SheetTitle>Add a walk-in</SheetTitle>
          <SheetDescription>For a driver who did not book through RaceHub.</SheetDescription>
        </SheetHeader>
        <div className="px-4 pb-4">
          <WalkInPanel eventId={eventId} showHeading={false} />
        </div>
      </SheetContent>
    </Sheet>
  );
}
