import { useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import type { RaceFormatConfig } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/**
 * What a new race format of each type starts with, as the server defines it. {@code defaultConfigFor} answers
 * undefined until the defaults have loaded, so a control that starts a new format should wait for {@code ready}.
 * The defaults change only with a new release, so they are fetched once.
 */
export function useFormatDefaults() {
  const { data } = useQuery({
    queryKey: adminQueryKeys.formats.defaults(),
    queryFn: adminApi.formats.defaults,
    staleTime: Infinity,
  });
  const defaultConfigFor = useCallback(
    (type: RaceFormatConfig['type']): RaceFormatConfig | undefined => data?.find(c => c.type === type),
    [data],
  );
  return { defaultConfigFor, ready: data !== undefined };
}

/** What a new day-planner span starts with, as the server defines it; undefined until loaded. */
export function useDayPlanDefaults() {
  return useQuery({
    queryKey: adminQueryKeys.dayPlan.defaults(),
    queryFn: adminApi.dayPlan.defaults,
    staleTime: Infinity,
  });
}

/** The numbers the round generator starts from for an event, worked out by the server; fetched when {@code enabled}. */
export function useRoundDefaults(eventId: number, enabled: boolean) {
  return useQuery({
    queryKey: adminQueryKeys.events.roundDefaults(eventId),
    queryFn: () => adminApi.getRoundDefaults(eventId),
    enabled: enabled && eventId > 0,
    // The suggestion depends on the event's classes; the wizard drops it when it closes, so each opening reads afresh
    staleTime: 0,
  });
}
