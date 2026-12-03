// Transponder swap as a small dialog on the cockpit (experimental switch swapPopover), so a driver whose transponder
// failed can be fixed without leaving the race. It is the same search-and-swap form as the Transponders page.
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import TransponderSwap from '../transponders/TransponderSwap';

interface Props {
  eventId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export function SwapTransponderDialog({ eventId, open, onOpenChange }: Props) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Swap a transponder</DialogTitle>
          <DialogDescription>Search for the driver, then enter the new number. Not allowed during their race.</DialogDescription>
        </DialogHeader>
        <TransponderSwap eventId={eventId} />
      </DialogContent>
    </Dialog>
  );
}
