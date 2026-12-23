'use client';

import { useState } from 'react';
import { PrivateCasePhoto } from '@/components/app/private-case-photo';
import { cn } from '@/lib/utils';
import { CasePhoto, publicPhotoUrl } from './case-photo';

/** Main case photo with a thumbnail strip when there is more than one. Falls back to the silhouette. */
export function CaseGallery({ caseId, photoIds, alt, className, own }: {
  caseId: number;
  photoIds: number[];
  alt: string;
  className?: string;
  /** The reporter's own case, whose photos may not be public yet. */
  own?: boolean;
}) {
  const [picked, setPicked] = useState<number>();
  // Derived so a refetch that adds or removes photos never leaves a stale or empty selection.
  const selected = picked !== undefined && photoIds.includes(picked) ? picked : photoIds[0];
  const Photo = own ? PrivateCasePhoto : CasePhoto;
  return (
    <div className={cn('flex flex-col gap-2', className)}>
      {/* From md up the photo fills the grid row, so its bottom lines up with the details beside it. */}
      <div className="relative md:min-h-64 md:flex-1">
        {/* keyed so a failed image doesn't hide the next one the user picks */}
        <Photo key={selected} caseId={caseId} photoId={selected} alt={alt}
          className="aspect-[4/3] md:absolute md:inset-0 md:aspect-auto" />
      </div>
      {photoIds.length > 1 && (
        <ul className="flex gap-2 overflow-x-auto">
          {photoIds.map((id, i) => (
            <li key={id} className="shrink-0">
              <button type="button" onClick={() => setPicked(id)} aria-label={`Photo ${i + 1} of ${photoIds.length}`}
                aria-pressed={id === selected}
                className={cn('block size-14 overflow-hidden rounded-lg ring-1 ring-white/10',
                  id === selected && 'ring-2 ring-brand')}>
                {own ? (
                  <PrivateCasePhoto caseId={caseId} photoId={id} alt="" className="size-full rounded-none" />
                ) : (
                  <img src={publicPhotoUrl(caseId, id)} alt="" className="size-full object-cover" loading="lazy"
                    onError={(e) => { e.currentTarget.style.visibility = 'hidden'; }} />
                )}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
