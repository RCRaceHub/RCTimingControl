import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** The club's day templates without their plans (#871). */
export function useDayTemplates() {
  return useQuery({
    queryKey: adminQueryKeys.dayTemplates.all(),
    queryFn: adminApi.dayTemplates.list,
  });
}

/** Saves an event's day plan as a new template. */
export function useSaveDayTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { eventId: number; name: string; description?: string; replaceExisting?: boolean }) =>
      adminApi.dayTemplates.save(body),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.dayTemplates.all() }),
  });
}

/** Renames a template and changes its description. */
export function useUpdateDayTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...body }: { id: number; name: string; description?: string }) =>
      adminApi.dayTemplates.update(id, body),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.dayTemplates.all() }),
  });
}

/** Deletes a template (admin only); plans already made from it stay. */
export function useDeleteDayTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => adminApi.dayTemplates.delete(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.dayTemplates.all() }),
  });
}

/** Replaces an event's day plan with a copy of a template. */
export function useApplyDayTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, eventId, onlyIfEmpty }: { id: number; eventId: number; onlyIfEmpty?: boolean }) =>
      adminApi.dayTemplates.apply(id, eventId, onlyIfEmpty),
    // The planner shows the event's plan from its cache, so it must read the new one
    onSuccess: (_result, { eventId }) => qc.invalidateQueries({ queryKey: adminQueryKeys.dayPlan.forEvent(eventId) }),
  });
}

/** Puts an event's classes that no plan group holds into the plan groups of a day template. */
export function usePlaceDayTemplateClasses() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, eventId }: { id: number; eventId: number }) => adminApi.dayTemplates.placeClasses(id, eventId),
    onSuccess: (_result, { eventId }) => qc.invalidateQueries({ queryKey: adminQueryKeys.dayPlan.forEvent(eventId) }),
  });
}
