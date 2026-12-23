import { useQuery } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import type { HomeCase } from '@/components/ct/home-case-card';

export type HomePage = Schemas['PublicHomeResponse'];

/** The home page sections, picked by the server; no case appears twice. */
export function useHome() {
  return useQuery({
    queryKey: ['public-home'],
    queryFn: async () => unwrap<HomePage>(await api.GET('/api/public/home')),
  });
}

export function toHomeCase(summary: Schemas['PublicCaseSummaryResponse']): HomeCase {
  return {
    id: summary.id!,
    fullName: summary.fullName!,
    age: summary.age!,
    region: summary.region!,
    lastSeenDate: summary.lastSeenDate!,
    thumbnailPhotoId: summary.thumbnailPhotoId,
    viewCount: summary.viewCount,
  };
}
