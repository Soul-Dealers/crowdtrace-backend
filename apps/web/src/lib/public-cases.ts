import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import type { CaseTileData } from '@/components/ct/case-tile';
import { CASE_STATUSES, REGIONS } from '@/lib/enums';

export type PublicCaseFilters = {
  name?: string;
  status?: (typeof CASE_STATUSES)[number];
  region?: (typeof REGIONS)[number];
  ageMin?: number;
  ageMax?: number;
};

/** The API rejects shorter name searches. */
export const MIN_NAME_LENGTH = 3;

async function fetchPublicCases(filters: PublicCaseFilters, size: number, cursor?: string) {
  return unwrap<Schemas['PublicCaseCursorResponse']>(
    await api.GET('/api/public/cases', {
      params: {
        query: {
          name: filters.name || undefined,
          region: filters.region,
          status: filters.status ? [filters.status] : undefined,
          ageMin: filters.ageMin,
          ageMax: filters.ageMax,
          cursor,
          size,
        },
      },
    }),
  );
}

/** Cursor-paged public search; pages are cached per filter set. */
export function usePublicCases(filters: PublicCaseFilters, size = 20) {
  return useInfiniteQuery({
    queryKey: ['public-cases', filters, size],
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) => fetchPublicCases(filters, size, pageParam),
    getNextPageParam: (last) => (last.hasNext ? (last.nextCursor ?? undefined) : undefined),
  });
}

/** The few newest cases matching a partly typed name. */
export function useCaseSuggestions(filters: PublicCaseFilters & { name: string }, enabled: boolean) {
  return useQuery({
    queryKey: ['case-suggestions', filters],
    queryFn: async () => (await fetchPublicCases(filters, 5)).content ?? [],
    // A refresh could reorder the list under the reader's selection.
    staleTime: 60_000,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    enabled: enabled && filters.name.length >= MIN_NAME_LENGTH,
  });
}

export function toTile(summary: Schemas['PublicCaseSummaryResponse']): CaseTileData {
  return {
    id: summary.id!,
    fullName: summary.fullName!,
    age: summary.age!,
    region: summary.region!,
    lastSeenDate: summary.lastSeenDate!,
    caseStatus: summary.caseStatus!,
    thumbnailPhotoId: summary.thumbnailPhotoId,
    viewCount: summary.viewCount,
  };
}
