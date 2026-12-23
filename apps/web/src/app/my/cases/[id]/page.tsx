'use client';

import { useQuery } from '@tanstack/react-query';
import { MessagesSquare } from 'lucide-react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { DetailList } from '@/components/app/detail-list';
import { FormMessage } from '@/components/app/form';
import { LifecycleActions } from '@/components/app/lifecycle-actions';
import { RequireAuth } from '@/components/app/require-auth';
import { SightingReviewList } from '@/components/app/sighting-review-list';
import { StatusBadge } from '@/components/app/status-badge';
import { Panel } from '@/components/ct/panel';
import { buttonVariants } from '@/components/ui/button';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import { formatDate, humanize } from '@/lib/enums';

/** Sightings sent to the family's case; a sighting notification links here with #sightings. */
function Sightings({ caseId, open }: { caseId: number; open: boolean }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (window.location.hash === '#sightings') ref.current?.scrollIntoView({ block: 'start' });
  }, []);
  return (
    <div ref={ref} id="sightings" className="scroll-mt-4">
      <Panel title="Sightings" meta="Only you and moderators see these">
        <SightingReviewList caseId={caseId} as="family" readOnly={!open} />
      </Panel>
    </div>
  );
}

function ReporterCase({ id }: { id: number }) {
  const queryKey = ['reporter-case', id];
  const query = useQuery({
    queryKey,
    queryFn: async () =>
      unwrap<Schemas['ReporterCaseResponse']>(
        await api.GET('/api/user/cases/{id}', { params: { path: { id } } }),
      ),
  });

  if (query.isPending) return <div className="h-60 animate-pulse rounded-2xl bg-muted" aria-busy />;
  if (query.isError) return <FormMessage error={(query.error as Error).message} />;
  const c = query.data;

  return (
    <div className="grid max-w-3xl gap-6">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-semibold sm:text-3xl">{c.fullName}</h1>
        <StatusBadge status={c.reviewStatus} />
        <StatusBadge status={c.caseStatus} />
        {/* Only approved cases have a public page. */}
        {c.reviewStatus === 'APPROVED' && (
          <Link
            href={`/cases/${c.id}?tab=discussion`}
            className={buttonVariants({ size: 'sm', variant: 'outline', className: 'ml-auto' })}
          >
            <MessagesSquare aria-hidden /> Go to case page
          </Link>
        )}
      </div>
      <DetailList
        items={[
          ['Submitted', formatDate(c.submittedAt)],
          ['Approved', c.approvedAt && formatDate(c.approvedAt)],
          ['Age', c.age],
          ['Gender', humanize(c.gender)],
          ['Region', humanize(c.region)],
          ['Last seen', formatDate(c.lastSeenDate)],
          ['Last seen at', c.lastSeenLocation],
          ['Description', c.physicalDescription],
          ['Clothing', c.clothing],
          ['Circumstances', c.circumstances],
          ['Contact', [c.publicContactNumber, ...(c.additionalContactNumbers ?? [])].join(', ')],
          ['Closing statement', c.closingStatement],
        ]}
      />
      {c.reviewStatus === 'APPROVED' && (
        <LifecycleActions caseId={c.id!} version={c.version!} as="reporter" queryKey={queryKey} />
      )}
      {/* Anything the family's case was approved for keeps its sightings readable, a takedown included. */}
      {c.approvedAt && (
        <Sightings caseId={c.id!} open={c.reviewStatus === 'APPROVED' && c.caseStatus === 'MISSING'} />
      )}
    </div>
  );
}

export default function MyCasePage() {
  const { id } = useParams<{ id: string }>();
  return (
    <>
      <RequireAuth>
        <ReporterCase id={Number(id)} />
      </RequireAuth>
    </>
  );
}
