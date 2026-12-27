import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import type { FormatUsageDto, RaceFormatConfig } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

export function useFormatsList() {
  return useQuery({
    queryKey: adminQueryKeys.formats.all(),
    queryFn: adminApi.formats.list,
  });
}

/** Which events and classes hold a copy of a template; off while no template is picked. */
export function useFormatUsage(id: number | null) {
  return useQuery({
    queryKey: adminQueryKeys.formats.usage(id ?? 0),
    queryFn: () => adminApi.formats.usage(id as number),
    enabled: id !== null,
  });
}

export function useCreateFormat() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { name: string; config: RaceFormatConfig }) =>
      adminApi.formats.create(body),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.formats.all() }),
  });
}

export function useUpdateFormat() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: { name: string; config: RaceFormatConfig } }) =>
      adminApi.formats.update(id, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: adminQueryKeys.formats.all() });
      // Events keep their own copy, so a saved edit changes which classes differ from their template
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() });
    },
  });
}

export function useDeleteFormat() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => adminApi.formats.delete(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: adminQueryKeys.formats.all() }),
  });
}

/**
 * Copies a template again onto each listed class, one at a time, keeping the class's overrides. Every class is tried;
 * the ones the server refused come back by name, with its reason for the first.
 */
export function useUpdateClassesFromTemplate() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (classes: FormatUsageDto['updatable']) => {
      const failed: string[] = [];
      let reason: unknown = null;
      for (const c of classes) {
        try {
          await adminApi.updateEventClassFromTemplate(c.eventId, c.eventClassId, true);
        } catch (error) {
          failed.push(`${c.eventName}: ${c.className}`);
          reason ??= error;
        }
      }
      return { updated: classes.length - failed.length, failed, reason };
    },
    onSettled: () => qc.invalidateQueries({ queryKey: adminQueryKeys.events.all() }),
  });
}

/** A template's usage asked for now, after a save, when the cached answer is from before it. */
export function useFetchFormatUsage() {
  return useMutation({ mutationFn: (id: number) => adminApi.formats.usage(id) });
}
