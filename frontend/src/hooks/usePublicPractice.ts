import { useQuery } from '@tanstack/react-query';
import { getPublicPractice } from '@/lib/boardsApi';
import { publicQueryKeys } from './publicQueryKeys';

/** How often a phone asks for the practice table: laps are a few seconds apart at best, so this is plenty. */
const REFRESH_MS = 4000;

/**
 * The open practice table for drivers' phones, refreshed every few seconds.
 */
export function usePublicPractice() {
  return useQuery({
    queryKey: publicQueryKeys.boards.practice(),
    queryFn: getPublicPractice,
    refetchInterval: REFRESH_MS,
    retry: false,
  });
}
