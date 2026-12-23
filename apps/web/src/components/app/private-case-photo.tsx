'use client';

import { useQuery } from '@tanstack/react-query';
import { UserRound } from 'lucide-react';
import { useState } from 'react';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import { cn } from '@/lib/utils';

/**
 * A case photo that may not be public yet, through a signed link: the reporter's own, or a moderator's view of a
 * waiting edit. Moderators' links are logged, so nothing refetches in the background.
 */
export function PrivateCasePhoto({ caseId, photoId, alt, as = 'reporter', className }: {
  caseId: number;
  photoId?: number;
  alt: string;
  as?: 'reporter' | 'moderator';
  className?: string;
}) {
  const [failed, setFailed] = useState(false);
  const link = useQuery({
    queryKey: ['private-case-photo', as, caseId, photoId],
    enabled: photoId !== undefined,
    staleTime: as === 'reporter' ? 240_000 : 50_000,
    refetchOnWindowFocus: false,
    retry: false,
    queryFn: async () => {
      const path = { id: caseId, fileId: photoId! };
      return unwrap<Schemas['SignedFileUrl']>(as === 'reporter'
        ? await api.GET('/api/user/cases/{id}/photos/{fileId}/url', { params: { path } })
        : await api.GET('/api/v1/admin/review/cases/{id}/files/{fileId}/url', {
            params: { path, query: { inline: true } },
          })).url;
    },
  });
  return (
    <div className={cn('relative overflow-hidden rounded-2xl bg-panel ring-1 ring-white/5', className)}>
      {link.data && !failed ? (
        <img src={link.data} alt={alt} referrerPolicy="no-referrer" className="size-full object-cover"
          onError={() => setFailed(true)} />
      ) : photoId !== undefined && link.isPending ? (
        <div className="size-full animate-pulse bg-muted" aria-busy />
      ) : (
        <div className="flex size-full items-center justify-center" aria-label={`${alt}: no photo`} role="img">
          <UserRound className="size-2/5 text-[#d9d9d9]" strokeWidth={1.5} />
        </div>
      )}
    </div>
  );
}
