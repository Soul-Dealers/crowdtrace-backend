'use client';

import Link from 'next/link';
import { RequireAuth } from '@/components/app/require-auth';
import { SightingResult } from '@/components/app/sighting-form';
import { Panel } from '@/components/ct/panel';
import { errorMessage } from '@/lib/api/client';
import { formatShortDate } from '@/lib/case-display';
import { helpedText, useAllMySightings } from '@/lib/sightings';

function YourSightings() {
  const query = useAllMySightings();
  const items = query.data?.pages.flatMap((page) => page.sightings.content) ?? [];
  const helped = query.data?.pages[0].helped ?? 0;

  return (
    <div className="mx-auto w-full max-w-2xl space-y-5">
      <header>
        <h1 className="text-2xl font-semibold sm:text-3xl">Your Sightings</h1>
        {helped > 0 && <p className="text-success">{helpedText(helped)}</p>}
      </header>

      {query.isError && <p className="text-sm text-destructive">{errorMessage(query.error)}</p>}
      {query.isPending && <div className="h-40 animate-pulse rounded-2xl bg-muted" aria-busy />}
      {/* A page can be empty while more remain: the API leaves out cases that are no longer public. */}
      {query.isSuccess && items.length === 0 && !query.hasNextPage && (
        <p className="py-10 text-center text-muted-foreground">No sightings to show.</p>
      )}

      {items.length > 0 && (
        <Panel>
          <ul aria-label="Your sightings" className="divide-y divide-border">
            {items.map(({ caseId, caseFullName, sighting }) => (
              <li key={sighting.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3">
                <div className="min-w-0 flex-1 basis-48">
                  <Link href={`/cases/${caseId}`} className="font-medium hover:underline">{caseFullName}</Link>
                  <p className="break-words text-sm text-muted-foreground">
                    Seen {formatShortDate(sighting.seenOn)} · {sighting.area}
                  </p>
                </div>
                <SightingResult sighting={sighting} />
              </li>
            ))}
          </ul>
        </Panel>
      )}

      {query.hasNextPage && (
        <div className="flex justify-center">
          <button type="button" onClick={() => query.fetchNextPage()} disabled={query.isFetchingNextPage}
            className="rounded-full border border-border px-5 py-2 text-sm text-text-secondary hover:text-foreground disabled:opacity-50">
            {query.isFetchingNextPage ? 'Loading…' : 'Load more'}
          </button>
        </div>
      )}
    </div>
  );
}

export default function YourSightingsPage() {
  return <RequireAuth><YourSightings /></RequireAuth>;
}
