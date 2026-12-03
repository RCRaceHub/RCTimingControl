import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

export function useAdminBackups() {
  return useQuery({
    queryKey: adminQueryKeys.backups.all(),
    queryFn: adminApi.backups.list,
  });
}

export function useBackupNow() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: adminApi.backups.create,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.backups.all() }),
  });
}

export function useRetentionPolicy() {
  return useQuery({
    queryKey: adminQueryKeys.retention.policy(),
    queryFn: adminApi.retention.policy,
  });
}

/** Downloads one backup file and saves it through the browser. */
export function useDownloadBackup() {
  return useMutation({
    mutationFn: adminApi.backups.download,
    onSuccess: ({ blob, filename }) => {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    },
  });
}
