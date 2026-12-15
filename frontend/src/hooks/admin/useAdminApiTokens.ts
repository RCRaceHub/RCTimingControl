import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** The API tokens, newest first (#750). */
export function useAdminApiTokens() {
  return useQuery({
    queryKey: adminQueryKeys.apiTokens.all(),
    queryFn: adminApi.apiTokens.list,
  });
}

/** Makes a token. The result holds its value, which the server never shows again. */
export function useCreateApiToken() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: adminApi.apiTokens.create,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.apiTokens.all() }),
  });
}

/** Revokes a token at once; the row stays in the list as revoked. */
export function useRevokeApiToken() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: adminApi.apiTokens.revoke,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.apiTokens.all() }),
  });
}
