import { useMutation, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '@/lib/adminApi';
import type { ImportedPhotoItem, ImportedPhotoLink, ImportedPhotosResult } from '@/lib/adminApi';
import { removeBackground } from '@/lib/backgroundRemoval';
import { adminQueryKeys } from './adminQueryKeys';

/** Links sent to the server in one request, so progress shows and a stop takes effect between batches. */
export const PHOTO_BATCH_SIZE = 25;

/** What fetching the pictures of an import came to; {@code cutOut} and {@code cutOutFailed} count the background removals. */
export interface FetchedPhotosOutcome extends ImportedPhotosResult {
  cutOut: number;
  cutOutFailed: number;
  /** The pictures whose cut-out failed, kept as fetched, each with the reason */
  cutOutFailures: ImportedPhotoItem[];
  /** True when the official stopped the fetch (or closed the dialog) before every link was tried */
  stopped: boolean;
}

/** How far a fetch has got: links tried so far, out of all of them, and the cut-outs done of those stored. */
export interface PhotoFetchProgress {
  done: number;
  total: number;
  batch: number;
  batches: number;
  cutOutDone: number;
  cutOutTotal: number;
}

async function download(url: string): Promise<File> {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`The picture could not be read back (${response.status})`);
  return new File([await response.blob()], 'photo.png', { type: 'image/png' });
}

function reason(e: unknown): string {
  return e instanceof Error && e.message ? e.message : 'The background could not be removed';
}

/**
 * Fetches the pictures an entry import named (#699, #703) and, when asked, cuts the background out of each one stored.
 * The server fetches them (the browser could not, whatever the picture host allows) and stores them as uploaded,
 * {@link PHOTO_BATCH_SIZE} links per request; the cut-out then runs here, in the browser, with the same model as an
 * upload (#698), and replaces the stored picture through the ordinary upload endpoints. A cut-out that fails keeps the
 * picture as fetched and is listed with its reason. Aborting the signal stops after the picture in hand and returns
 * what was done, marked {@code stopped}.
 */
export function useFetchImportedPhotos(eventId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (args: {
      links: ImportedPhotoLink[];
      replaceExisting: boolean;
      removeBackground: boolean;
      signal?: AbortSignal;
      onProgress?: (progress: PhotoFetchProgress) => void;
    }): Promise<FetchedPhotosOutcome> => {
      const { links, signal, onProgress } = args;
      const batches = Math.max(1, Math.ceil(links.length / PHOTO_BATCH_SIZE));
      const total: FetchedPhotosOutcome = {
        stored: 0,
        skipped: 0,
        failed: 0,
        items: [],
        cutOut: 0,
        cutOutFailed: 0,
        cutOutFailures: [],
        stopped: false,
      };
      let cutOutTotal = 0;
      for (let b = 0; b < batches; b++) {
        if (signal?.aborted) {
          total.stopped = true;
          break;
        }
        const batch = links.slice(b * PHOTO_BATCH_SIZE, (b + 1) * PHOTO_BATCH_SIZE);
        const result = await adminApi.importPhotos(eventId, batch, args.replaceExisting);
        total.stored += result.stored;
        total.skipped += result.skipped;
        total.failed += result.failed;
        total.items.push(...result.items);
        const toCut = args.removeBackground
          ? result.items.filter(i => i.status === 'STORED' && i.storedUrl)
          : [];
        cutOutTotal += toCut.length;
        const report = () =>
          onProgress?.({
            done: Math.min(links.length, (b + 1) * PHOTO_BATCH_SIZE),
            total: links.length,
            batch: b + 1,
            batches,
            cutOutDone: total.cutOut + total.cutOutFailed,
            cutOutTotal,
          });
        report();
        for (const item of toCut) {
          if (signal?.aborted) {
            total.stopped = true;
            break;
          }
          try {
            const file = new File([await removeBackground(await download(item.storedUrl as string))], 'photo.png', {
              type: 'image/png',
            });
            if (item.kind === 'HEADSHOT' && item.competitorId != null) {
              await adminApi.uploadHeadshot(item.competitorId, file);
            } else if (item.entryId != null) {
              await adminApi.uploadCarPhoto(item.entryId, file);
            }
            total.cutOut++;
          } catch (e) {
            total.cutOutFailed++;
            total.cutOutFailures.push({ ...item, message: reason(e) });
          }
          report();
        }
        if (total.stopped) break;
      }
      return total;
    },
    onSettled: () => {
      qc.invalidateQueries({ queryKey: adminQueryKeys.events.detail(eventId) });
      qc.invalidateQueries({ queryKey: adminQueryKeys.competitors.all() });
    },
  });
}
