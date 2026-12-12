import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import { adminQueryKeys } from './adminQueryKeys';

/** The features in test and which are on (#886). Any official may read it, so the menu can hide itself when empty. */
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
    mutationFn: (enabled: Record<string, boolean>) => adminApi.experimental.save(enabled),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.experimental.settings() }),
  });
}

/** The experimental switches the frontend gates on; the keys match `ExperimentalFeatures.LIVE`. */
export type ExperimentKey = 'nextHeatButton' | 'raceKeys' | 'quickFinish' | 'wrongHeatBulk' | 'marshalLaps' | 'reportDialog' | 'walkInDrawer' | 'swapPopover' | 'pinnedWrongHeat' | 'wrongHeatUnderResults' | 'startMeetingButton' | 'plannerPrefill' | 'copyMeeting' | 'entryQuickAdd' | 'entryPaste' | 'entryInlineTransponder' | 'meetingChecklist' | 'dayWrapUp' | 'printPage' | 'backupDownload' | 'menuGroups' | 'restoreGuide' | 'autoRunAsk' | 'rotateHeats' | 'landingChooser' | 'firstsTieBreak' | 'driverVoice' | 'overlayClock' | 'publicPractice' | 'announcerQueue' | 'voiceGrid';

/**
 * Whether the experimental feature {@code key} is switched on. False while the settings load or if they cannot be
 * read, so a screen behind a switch shows its current form until the answer arrives.
 */
export function useExperimentFlag(key: ExperimentKey): boolean {
  const { data } = useExperimentalSettings();
  return data?.features.find(f => f.key === key)?.enabled === true;
}
