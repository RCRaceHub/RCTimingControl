import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** The day template linked to each RaceHub race format, as format id to day template id (#871). */
export function useRaceHubDayTemplateLinks() {
  return useQuery({
    queryKey: adminQueryKeys.racehub.dayTemplateLinks(),
    queryFn: adminApi.raceHubDayTemplateLinks.list,
  });
}

/** Links a RaceHub race format to a day template for the whole club, or removes the link with a null template. */
export function useLinkRaceHubDayTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ formatId, dayTemplateId }: { formatId: string; dayTemplateId: number | null }) =>
      adminApi.raceHubDayTemplateLinks.link(formatId, dayTemplateId),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.racehub.dayTemplateLinks() }),
  });
}
