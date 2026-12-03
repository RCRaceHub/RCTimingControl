// Race control's walk-in page: add a driver who did not book through RaceHub. The flow itself is WalkInPanel, which the
// cockpit's walk-in drawer reuses.
import { useParams } from 'react-router-dom';
import { useHelpContent } from '@/context/HelpContext';
import { WalkInHelp } from '@/help/WalkInHelp';
import { WalkInPanel } from './WalkInPanel';

export default function WalkInPage() {
  const { eventId } = useParams<{ eventId: string }>();
  useHelpContent(WalkInHelp);
  return (
    <div className="h-full overflow-y-auto">
      <div className="mx-auto max-w-xl p-6">
        <WalkInPanel eventId={Number(eventId)} />
      </div>
    </div>
  );
}
