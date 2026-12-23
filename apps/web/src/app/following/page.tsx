'use client';

import Link from 'next/link';
import { RequireAuth } from '@/components/app/require-auth';
import { CaseTile } from '@/components/ct/case-tile';
import { errorMessage } from '@/lib/api/client';
import { useFollowedCases } from '@/lib/case-follow';
import { toTile } from '@/lib/public-cases';

function Following() {
  const query = useFollowedCases();
  const cases = query.data?.pages.flatMap((page) => page.content ?? []) ?? [];

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold sm:text-3xl">Following</h1>

      {query.isError && <p className="text-sm text-destructive">{errorMessage(query.error)}</p>}
      {query.isPending && <div className="h-40 animate-pulse rounded-2xl bg-muted" aria-busy />}
      {/* A page can be empty while more remain: the API leaves out cases that are no longer public. */}
      {query.isSuccess && cases.length === 0 && !query.hasNextPage && (
        <div className="space-y-3 py-10 text-center">
          <p className="text-muted-foreground">No followed cases to show.</p>
          <Link href="/cases" className="text-sm text-info hover:underline">Browse cases</Link>
        </div>
      )}

      <ul className="grid grid-cols-2 gap-x-4 gap-y-6 lg:grid-cols-4">
        {cases.map(({ followedCase }) => <li key={followedCase.id}><CaseTile item={toTile(followedCase)} /></li>)}
      </ul>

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

export default function FollowingPage() {
  return <RequireAuth><Following /></RequireAuth>;
}
