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
 * meeting's classes with their race formats and its day plan, moved to the new date. Entries and results are not
 * copied. Each step is its own request, so if one fails the event made so far is kept and the error reaches the
 * caller; classes that could not be copied (no format template recorded) are listed in {@code skippedClasses}.
 */
export function useCopyMeeting() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (vars: { name: string; eventDate: string; trackId: number | null; sourceEventId: number }) => {
      const source = await adminApi.getEvent(vars.sourceEventId);
      const sourceDate = (await adminApi.listEvents()).find(e => e.id === vars.sourceEventId)?.eventDate;
      const sourcePlan = await adminApi.dayPlan.get(vars.sourceEventId);
      const created = await adminApi.createEvent({
        name: vars.name, eventDate: vars.eventDate, trackId: vars.trackId ?? source.trackId,
      });
      try {
        const idMap = new Map<number, number>();
        let skippedClasses = 0;
        for (const cls of source.classes) {
          if (cls.racingClassId == null || cls.templateId == null) {
            skippedClasses += 1;
            continue;
          }
          const added = await adminApi.addEventClass(created.id, { racingClassId: cls.racingClassId, templateId: cls.templateId });
          idMap.set(cls.id, added.id);
        }
        if (sourcePlan.days.some(d => d.spans.length > 0)) {
          const shift = sourceDate ? daysBetween(sourceDate, vars.eventDate) : 0;
          await adminApi.dayPlan.save(created.id, copiedDays(sourcePlan, idMap, shift),
            copiedFormats(sourcePlan.classFormats, idMap));
        }
        return { eventId: created.id, skippedClasses };
      } catch (error) {
        throw Object.assign(error as object, { createdEventId: created.id });
      } finally {
        void qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
      }
    },
  });
}
