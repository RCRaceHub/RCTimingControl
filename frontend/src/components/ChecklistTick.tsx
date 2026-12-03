import { Check, Circle, Minus } from 'lucide-react';

/** A checklist mark: done, still to do, or (for a job the system cannot know) a neutral dash. */
export function ChecklistTick({ state }: { state: 'done' | 'todo' | 'unknown' }) {
  if (state === 'done') return <Check className="h-4 w-4 text-success" aria-label="Done" />;
  if (state === 'todo') return <Circle className="h-4 w-4 text-muted-foreground" aria-label="Still to do" />;
  return <Minus className="h-4 w-4 text-muted-foreground" aria-hidden="true" />;
}
