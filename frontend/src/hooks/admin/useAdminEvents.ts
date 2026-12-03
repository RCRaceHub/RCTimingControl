import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { copiedDays, copiedFormats, daysBetween } from '@/lib/copyMeeting';
import type { EventStatus, UpdateEventRequest, CreateEventRequest } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

export function useAdminEventsList() {
  return useQuery({
    queryKey: adminQueryKeys.events.all(),
    queryFn: adminApi.listEvents,
  });
}

export function useAdminEventDetail(id: number) {
  return useQuery({
    queryKey: adminQueryKeys.events.detail(id),
    queryFn: () => adminApi.getEvent(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

export function useCreateAdminEvent() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateEventRequest) => adminApi.createEvent(body),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() }),
  });
}

export function useUpdateAdminEvent(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: UpdateEventRequest) => adminApi.updateEvent(id, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.detail(id) });
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
    },
  });
}

export function useTransitionEvent(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (targetStatus: EventStatus) => adminApi.transitionEvent(id, targetStatus),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.detail(id) });
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
    },
  });
}

/**
 * Creates a meeting as a copy of a previous one (experimental switch copyMeeting): the new event, then the previous
 * meeting's classes and its day plan with every class's race format, moved to the new date. Entries and results are
 * not copied. Each step is its own request: a class that cannot be added is counted in {@code skippedClasses} and
 * the rest carry on, and a plan that cannot be saved is reported in {@code planSaved}. A class whose format came from
 * the planner has no template, so it is added with the first template and then given its real format through the
 * plan save. If the event itself is made but a later step throws, the error carries {@code createdEventId}.
 */
export function useCopyMeeting() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (vars: { name: string; eventDate: string; trackId: number | null; sourceEventId: number }) => {
      const [source, sourcePlan, templates] = await Promise.all([
        adminApi.getEvent(vars.sourceEventId), adminApi.dayPlan.get(vars.sourceEventId), adminApi.formats.list(),
      ]);
      const created = await adminApi.createEvent({
        name: vars.name, eventDate: vars.eventDate, trackId: vars.trackId ?? source.trackId,
      });
      try {
        const idMap = new Map<number, number>();
        let skippedClasses = 0;
        for (const cls of source.classes) {
          const templateId = cls.templateId ?? templates[0]?.id;
          if (cls.racingClassId == null || templateId == null) {
            skippedClasses += 1;
            continue;
          }
          try {
            const added = await adminApi.addEventClass(created.id, { racingClassId: cls.racingClassId, templateId });
            idMap.set(cls.id, added.id);
          } catch {
            skippedClasses += 1;
          }
        }
        let planSaved = true;
        if (idMap.size > 0) {
          try {
            const shift = daysBetween(source.eventDate, vars.eventDate);
            await adminApi.dayPlan.save(created.id, copiedDays(sourcePlan, idMap, shift),
              copiedFormats(sourcePlan.classFormats, idMap));
          } catch {
            planSaved = false;
          }
        }
        return { eventId: created.id, skippedClasses, planSaved };
      } catch (error) {
        throw typeof error === 'object' && error !== null
          ? Object.assign(error, { createdEventId: created.id }) : error;
      } finally {
        void qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
      }
    },
  });
}
