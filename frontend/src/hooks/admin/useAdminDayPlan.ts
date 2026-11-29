import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi, type DayPlanDayDto } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** An event's day plan and what is missing from it (#873). */
export function useDayPlan(eventId: number) {
  return useQuery({
    queryKey: adminQueryKeys.dayPlan.forEvent(eventId),
    queryFn: () => adminApi.dayPlan.get(eventId),
    enabled: Number.isFinite(eventId) && eventId > 0,
  });
}

/** Saves the whole plan (race director or admin) and shows the server's copy. */
export function useSaveDayPlan(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (days: DayPlanDayDto[]) => adminApi.dayPlan.save(eventId, days),
    onSuccess: (plan) => queryClient.setQueryData(adminQueryKeys.dayPlan.forEvent(eventId), plan),
  });
}
