'use client';

import Link from 'next/link';
import { useState } from 'react';
import { publicPhotoUrl } from './case-photo';
import { initials } from './avatar-initials';
import { Pill } from './pill';
import { ViewCount } from './view-count';
import { daysSince, formatShortDate, humanRegion } from '@/lib/case-display';
import { cn } from '@/lib/utils';

export type HomeCase = {
  id: number;
  fullName: string;
  age: number;
  region: string;
  lastSeenDate: string;
  thumbnailPhotoId?: number | null;
  viewCount?: number;
};

/** The photo, or the person's initials at photo size when there is none or it fails to load. */
function PhotoOrInitials({ item, className, initialsClassName = 'text-4xl' }: {
  item: HomeCase;
  className: string;
  initialsClassName?: string;
}) {
  const [failed, setFailed] = useState(false);
  return (
    <div className={cn('overflow-hidden rounded-xl bg-panel ring-1 ring-white/5', className)}>
      {item.thumbnailPhotoId && !failed ? (
        // A plain img: the photo URL redirects to a short-lived signed URL, which next/image would cache.
        <img src={publicPhotoUrl(item.id, item.thumbnailPhotoId)} alt={item.fullName} loading="lazy"
          className="size-full object-cover" onError={() => setFailed(true)} />
      ) : (
        <div role="img" aria-label={`${item.fullName}: no photo`}
          className={cn('flex size-full items-center justify-center bg-[#000a09] font-medium text-teal', initialsClassName)}>
          {initials(item.fullName)}
        </div>
      )}
    </div>
  );
}

/** Home page card: the photo leads, with a quiet "Missing N days" tag; no ticking timer. */
export function HomeCaseCard({ item }: { item: HomeCase }) {
  const days = daysSince(item.lastSeenDate);
  return (
    <Link href={`/cases/${item.id}`} className="group block space-y-2 p-3 transition-colors hover:bg-white/[0.02]">
      <div className="relative">
        <PhotoOrInitials item={item} className="aspect-square transition-transform group-hover:scale-[1.01]" />
        <span className="absolute bottom-2 left-2 rounded-full bg-black/75 px-2 py-0.5 text-xs text-white">
          Missing {days} {days === 1 ? 'day' : 'days'}
        </span>
      </div>
      <div className="truncate font-semibold leading-tight">{item.fullName}</div>
      <div className="text-sm text-text-secondary">
        {item.age} · {humanRegion(item.region)} · last seen {formatShortDate(item.lastSeenDate)}
      </div>
      <div className="flex items-center gap-3">
        <ViewCount count={item.viewCount} />
        {item.age < 18 && <Pill tone="danger">Under 18</Pill>}
      </div>
    </Link>
  );
}

/** Smaller card for "Recently found safe". */
export function FoundSafeCard({ item }: { item: HomeCase }) {
  return (
    <Link href={`/cases/${item.id}`} className="group flex items-center gap-3 p-3 transition-colors hover:bg-white/[0.02]">
      <PhotoOrInitials item={item} className="size-14 shrink-0" initialsClassName="text-base" />
      <div className="min-w-0 space-y-1">
        <div className="truncate text-sm font-medium">{item.fullName}</div>
        <span className="rounded-full bg-success/15 px-2 py-0.5 text-xs text-success">Found safe</span>
      </div>
    </Link>
  );
}
