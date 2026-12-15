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
    // The result holds the token's value, which is shown once: keep it no longer than the dialog needs
    gcTime: 0,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.apiTokens.all() }),
  });
}

/** Revokes a token at once; the row stays in the list as revoked. */
export function useRevokeApiToken() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: adminApi.apiTokens.revoke,
    // Also after a failure: another tab may have revoked it already
    onSettled: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.apiTokens.all() }),
  });
}
