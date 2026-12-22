import {
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query';
import { api, ApiError, errorMessage, unwrap, uploadCaseFile, type Schemas } from '@/lib/api/client';
import { useSession } from '@/lib/auth';

export type Reviewer = 'family' | 'admin';
export type Sighting = Schemas['SightingDetailResponse'];
export type OwnSighting = Schemas['OwnSightingResponse'];
export type Verdict = Schemas['MarkSightingRequest']['verdict'];
type Region = Schemas['SubmitSightingRequest']['region'];

export const MAX_SIGHTING_PHOTOS = 3;
export const MAX_AREA = 80;
export const MAX_DETAILS = 1000;
export const MAX_PUBLIC_AREA = 60;

const KEY = ['sightings'];

/** "3 Dec" for an ISO calendar date. */
export function formatDayMonth(isoDate: string): string {
  return new Date(`${isoDate.slice(0, 10)}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  });
}

/** The public list line: the area the checker chose, or the date only when the family hides areas. */
export function publicSightingLabel(s: Schemas['PublicSighting']): string {
  return s.publicArea ? `${s.publicArea} · ${formatDayMonth(s.seenOn)}` : formatDayMonth(s.seenOn);
}

/** Today in Africa/Accra, which is UTC all year. */
export function todayInAccra(now: Date = new Date()): string {
  return now.toISOString().slice(0, 10);
}

/** The editable public area starts as the sender's area, cut to what the public page allows. */
export function initialPublicArea(s: Pick<Sighting, 'publicArea' | 'area'>): string {
  return (s.publicArea ?? s.area).slice(0, MAX_PUBLIC_AREA);
}

export function ownStateLabel(state: OwnSighting['state']): string {
  return state === 'CHECKED' ? 'Checked' : 'Received';
}

export function sendErrorText(status: number, fallback: string): string {
  return status === 429 ? 'You’ve sent several sightings recently. Try again in an hour.' : fallback;
}

/** Credible sightings for the case page; only asked for while the case is missing. */
export function usePublicSightings(caseId: number, enabled = true) {
  return useQuery({
    queryKey: [...KEY, caseId, 'public'],
    enabled,
    retry: false,
    queryFn: async () =>
      unwrap<Schemas['PublicSightingsResponse']>(
        await api.GET('/api/public/cases/{caseId}/sightings', { params: { path: { caseId } } }),
      ),
  });
}

/** The signed-in user's own sightings of a case: states only, never the verdict. */
export function useMySightings(caseId: number) {
  const session = useSession();
  return useQuery({
    queryKey: [...KEY, caseId, 'mine'],
    enabled: !!session,
    queryFn: async () =>
      unwrap<OwnSighting[]>(
        await api.GET('/api/user/cases/{caseId}/sightings/mine', { params: { path: { caseId } } }),
      ),
  });
}

export interface SightingInput {
  seenOn: string;
  region: Region;
  area: string;
  details: string;
  photos: File[];
}

/** Uploads the photos as private sighting photos, then sends the sighting. Rejects with a message to show. */
export function useSubmitSighting(caseId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ photos, ...input }: SightingInput) => {
      if (photos.length > MAX_SIGHTING_PHOTOS) {
        throw new ApiError(`You can attach at most ${MAX_SIGHTING_PHOTOS} photos.`);
      }
      const photoFileIds = await Promise.all(
        photos.map((f) => uploadCaseFile(f, 'SIGHTING_PHOTO').then((r) => r.id!)),
      );
      const res = await api.POST('/api/user/cases/{caseId}/sightings', {
        params: { path: { caseId } },
        body: { ...input, photoFileIds },
      });
      if (res.error !== undefined || !res.response.ok) {
        throw new ApiError(sendErrorText(res.response.status, errorMessage(res.error)));
      }
      return unwrap<OwnSighting>(res);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: [...KEY, caseId, 'mine'] }),
  });
}

/** Every sighting of the case, unchecked first: the family's view or the moderators'. */
export function useCaseSightings(caseId: number, as: Reviewer) {
  return useQuery({
    queryKey: [...KEY, caseId, as],
    queryFn: async () => {
      const options = { params: { path: { caseId } } };
      return unwrap<Sighting[]>(
        as === 'family'
          ? await api.GET('/api/user/cases/{caseId}/sightings', options)
          : await api.GET('/api/v1/admin/cases/{caseId}/sightings', options),
      );
    },
  });
}

/** What a mark changes: the review list, the public panel and the moderator queue, never a photo link. */
export function invalidateAfterMark(qc: QueryClient, caseId: number, as: Reviewer) {
  return Promise.all([
    qc.invalidateQueries({ queryKey: [...KEY, caseId, as], exact: true }),
    qc.invalidateQueries({ queryKey: [...KEY, caseId, 'public'] }),
    qc.invalidateQueries({ queryKey: [...KEY, 'queue'] }),
  ]);
}

export function useMarkSighting(caseId: number, as: Reviewer) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ sightingId, verdict, publicArea }: {
      sightingId: number;
      verdict: Verdict;
      publicArea?: string;
    }) => {
      const options = {
        params: { path: { caseId, sightingId } },
        body: { verdict, publicArea: verdict === 'CREDIBLE' ? publicArea?.trim() : null },
      };
      const res =
        as === 'family'
          ? await api.PUT('/api/user/cases/{caseId}/sightings/{sightingId}/verdict', options)
          : await api.PUT('/api/v1/admin/cases/{caseId}/sightings/{sightingId}/verdict', options);
      if (res.error !== undefined || !res.response.ok) throw new ApiError(errorMessage(res.error));
    },
    // A mark changes the review list, the public panel and the moderator queue. Never the photo-link queries: a
    // moderator's link is audited every time it is issued.
    onSettled: () => invalidateAfterMark(qc, caseId, as),
  });
}

export function useSightingSettings(caseId: number, as: Reviewer) {
  return useQuery({
    queryKey: [...KEY, caseId, as, 'settings'],
    queryFn: async () => {
      const options = { params: { path: { caseId } } };
      return unwrap<Schemas['SightingSettingsResponse']>(
        as === 'family'
          ? await api.GET('/api/user/cases/{caseId}/sighting-settings', options)
          : await api.GET('/api/v1/admin/cases/{caseId}/sighting-settings', options),
      ).areasHidden;
    },
  });
}

export function useSetAreasHidden(caseId: number, as: Reviewer) {
  const qc = useQueryClient();
  return useMutation({
    // 204 has no envelope to unwrap.
    mutationFn: async (areasHidden: boolean) => {
      const options = { params: { path: { caseId } }, body: { areasHidden } };
      const res =
        as === 'family'
          ? await api.PUT('/api/user/cases/{caseId}/sighting-settings', options)
          : await api.PUT('/api/v1/admin/cases/{caseId}/sighting-settings', options);
      if (res.error !== undefined || !res.response.ok) throw new ApiError(errorMessage(res.error));
      return areasHidden;
    },
    onSuccess: (areasHidden) => {
      qc.setQueryData([...KEY, caseId, as, 'settings'], areasHidden);
      return qc.invalidateQueries({ queryKey: [...KEY, caseId, 'public'] });
    },
  });
}

/**
 * Unchecked sightings across cases, oldest first. The server bounds each scan, so a page can be short or empty while
 * more remain: follow nextCursor until hasNext is false.
 */
export function useSightingQueue(size = 20) {
  return useInfiniteQuery({
    queryKey: [...KEY, 'queue', size],
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) =>
      unwrap<Schemas['SightingQueueCursorResponse']>(
        await api.GET('/api/v1/admin/sightings', { params: { query: { cursor: pageParam, size } } }),
      ),
    getNextPageParam: (last) => (last.hasNext ? (last.nextCursor ?? undefined) : undefined),
  });
}

/**
 * A short-lived signed link to a private sighting photo, fetched when the photo is shown, like case evidence. Links
 * live a minute, so they are not refetched in the background.
 */
export function useSightingPhoto(caseId: number, sightingId: number, fileId: number, as: Reviewer) {
  return useQuery({
    queryKey: [...KEY, caseId, as, 'photo', sightingId, fileId],
    gcTime: 0,
    // Just under the link's one-minute life: a mounted photo keeps its link without issuing another.
    staleTime: 50_000,
    retry: false,
    refetchOnWindowFocus: false,
    queryFn: async () => {
      const options = { params: { path: { caseId, sightingId, fileId } } };
      return unwrap<Schemas['SignedFileUrl']>(
        as === 'family'
          ? await api.GET('/api/user/cases/{caseId}/sightings/{sightingId}/photos/{fileId}/url', options)
          : await api.GET('/api/v1/admin/cases/{caseId}/sightings/{sightingId}/photos/{fileId}/url', options),
      ).url;
    },
  });
}
