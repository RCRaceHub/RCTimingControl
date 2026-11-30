import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi, type DayPlanDayDto, type HeatLineupDto, type RaceFormatConfig } from '@/lib/adminApi';
import { raceControlQueryKeys } from '@/hooks/race-control/raceControlQueryKeys';
import { adminQueryKeys } from './adminQueryKeys';

/** An event's day plan and what is missing from it (#873). */
export function useDayPlan(eventId: number) {
  return useQuery({
    queryKey: adminQueryKeys.dayPlan.forEvent(eventId),
    queryFn: () => adminApi.dayPlan.get(eventId),
    enabled: Number.isFinite(eventId) && eventId > 0,
  });
}

/** Suggests each span's length from the event's entries and the classes' formats, for the plan as it stands now (#869). */
export function useEstimateDayPlan(eventId: number) {
  return useMutation({
    mutationFn: (vars: { days: DayPlanDayDto[]; classFormats: Record<number, RaceFormatConfig> }) =>
      adminApi.dayPlan.estimate(eventId, vars.days, vars.classFormats),
  });
}

/** Works out what generating would make for the saved plan, for the review screen (#885); nothing is stored. */
export function useGeneratePreview(eventId: number) {
  return useMutation({
    mutationFn: (maxCarsPerHeat: number | null) => adminApi.dayPlan.generatePreview(eventId, maxCarsPerHeat),
  });
}

/** Saves the whole plan and the classes' formats (race director or admin) and shows the server's copy. */
export function useSaveDayPlan(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { days: DayPlanDayDto[]; classFormats: Record<number, RaceFormatConfig> }) =>
      adminApi.dayPlan.save(eventId, vars.days, vars.classFormats),
    onSuccess: (plan) => queryClient.setQueryData(adminQueryKeys.dayPlan.forEvent(eventId), plan),
  });
}

/** Makes the event's heats and finals from its saved plan, or replaces the run order that has not started. */
export function useGenerateFromPlan(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { maxCarsPerHeat: number | null; replace: boolean; heatLineups?: HeatLineupDto[] }) =>
      adminApi.dayPlan.generate(eventId, vars.maxCarsPerHeat, vars.replace, vars.heatLineups),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: adminQueryKeys.events.detail(eventId) });
      queryClient.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.runOrder(eventId) });
    },
  });
}

/** Re-deals the event's uncalled qualifying heats from its finished practice. */
export function useSeedFromPractice(eventId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => adminApi.dayPlan.seedFromPractice(eventId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: adminQueryKeys.events.detail(eventId) });
      queryClient.invalidateQueries({ queryKey: raceControlQueryKeys.runOrder(eventId) });
    },
  });
}
