import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi, type ExperimentalSettingsDto } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** Which experimental features are on (#886). Any official may read it, so menus can follow it as features arrive. */
export function useExperimentalSettings() {
  return useQuery({
    queryKey: adminQueryKeys.experimental.settings(),
    queryFn: adminApi.experimental.get,
  });
}

/** Saves the switches (admin only) and asks for them again, so the menu follows. */
export function useSaveExperimentalSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (settings: ExperimentalSettingsDto) => adminApi.experimental.save(settings),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.experimental.settings() }),
  });
}
