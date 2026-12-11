import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  getSpokenAbbreviations,
  resetSpokenAbbreviations,
  saveSpokenAbbreviations,
  type SpokenAbbreviation,
} from '@/lib/audioApi';
import { adminQueryKeys } from './adminQueryKeys';

/** The club's spoken abbreviations, and saving or resetting them. */
export function useSpokenAbbreviations() {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: adminQueryKeys.spokenAbbreviations(),
    queryFn: getSpokenAbbreviations,
  });
  const onSuccess = (saved: SpokenAbbreviation[]) =>
    queryClient.setQueryData(adminQueryKeys.spokenAbbreviations(), saved);
  const save = useMutation({ mutationFn: saveSpokenAbbreviations, onSuccess });
  const reset = useMutation({ mutationFn: resetSpokenAbbreviations, onSuccess });
  return { query, save, reset };
}
