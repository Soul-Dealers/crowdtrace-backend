'use client';

import { ArrowLeft } from 'lucide-react';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { Suspense, useEffect, useState } from 'react';
import { FormMessage } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { SightingReviewList } from '@/components/app/sighting-review-list';
import { PageHeader } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { errorMessage } from '@/lib/api/client';
import { humanRegion, timeAgo } from '@/lib/case-display';
import { formatDayMonth, useSightingQueue } from '@/lib/sightings';

/** Opens one case's sightings, including checked ones, so a moderator can overrule a family's check. */
function CaseLookup() {
  const router = useRouter();
  const [value, setValue] = useState('');
  return (
    <form className="flex flex-wrap items-end gap-2"
      onSubmit={(e) => {
        e.preventDefault();
        if (/^\d+$/.test(value.trim())) router.push(`/admin/sightings?case=${value.trim()}`);
      }}>
      <div className="grid gap-1.5">
        <Label htmlFor="sighting-case">Case number</Label>
        <Input id="sighting-case" inputMode="numeric" pattern="\d+" required value={value}
          onChange={(e) => setValue(e.target.value)} className="w-40" />
      </div>
      <Button variant="outline">Open</Button>
    </form>
  );
}

function Queue() {
  const query = useSightingQueue();
  const items = query.data?.pages.flatMap((page) => page.content) ?? [];
  const { hasNextPage, isFetchingNextPage, fetchNextPage } = query;
  // A bounded scan can return an empty page with more behind it; keep going rather than show "none".
  useEffect(() => {
    if (query.isSuccess && items.length === 0 && hasNextPage && !isFetchingNextPage) fetchNextPage();
  }, [query.isSuccess, items.length, hasNextPage, isFetchingNextPage, fetchNextPage]);

  return (
    <div className="space-y-4">
      {query.isError && <FormMessage error={errorMessage(query.error)} />}
      {(query.isPending || (items.length === 0 && hasNextPage)) && (
        <div className="h-40 animate-pulse rounded-2xl bg-muted" aria-busy />
      )}
      {query.isSuccess && items.length === 0 && !hasNextPage && (
        <p className="py-10 text-center text-muted-foreground">No unchecked sightings.</p>
      )}
      {items.length > 0 && (
        <Panel>
          <ol aria-label="Unchecked sightings" className="divide-y divide-border">
            {items.map((s) => (
              <li key={s.id} className="relative flex hover:bg-white/[0.02] flex-wrap items-start justify-between gap-3 p-4">
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="font-medium">
                    {s.caseFullName} <span className="font-normal text-text-subtle">· Case {s.caseId}</span>
                  </p>
                  <p className="break-words text-sm text-text-secondary">
                    Seen {formatDayMonth(s.seenOn)} · {s.area}, {humanRegion(s.region)} Region
                  </p>
                  <p className="text-xs text-text-subtle">Sent {timeAgo(s.createdAt)}</p>
                </div>
                <Link href={`/admin/sightings?case=${s.caseId}`}
                  className="text-sm text-muted-foreground after:absolute after:inset-0 hover:text-foreground">Review</Link>
              </li>
            ))}
          </ol>
        </Panel>
      )}
      {items.length > 0 && hasNextPage && (
        <button type="button" onClick={() => fetchNextPage()} disabled={isFetchingNextPage}
          className="rounded-lg border border-border px-3 py-1.5 text-sm text-text-secondary hover:text-foreground disabled:opacity-60">
          {isFetchingNextPage ? 'Loading…' : 'Load more'}
        </button>
      )}
    </div>
  );
}

function CaseSightings({ caseId }: { caseId: number }) {
  return (
    <div className="space-y-4">
      <Link href="/admin/sightings" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Back to the queue
      </Link>
      <Panel title={`Case ${caseId}`}
        meta={<Link href={`/admin/cases/${caseId}`} className="hover:text-foreground">Open case</Link>}>
        <SightingReviewList caseId={caseId} as="admin" />
      </Panel>
    </div>
  );
}

function SightingsAdmin() {
  const param = useSearchParams().get('case');
  const caseId = param && /^\d+$/.test(param) ? Number(param) : null;
  return (
    <div className="space-y-5">
      <CaseLookup />
      {caseId ? <CaseSightings key={caseId} caseId={caseId} /> : <Queue />}
    </div>
  );
}

export default function AdminSightingsPage() {
  return (
    <div className="space-y-5">
      <PageHeader title="Sightings"
        description="Unchecked sightings on missing cases, oldest first. Open a case to change a check." />
      <RequireAuth admin>
        <Suspense>
          <SightingsAdmin />
        </Suspense>
      </RequireAuth>
    </div>
  );
}
