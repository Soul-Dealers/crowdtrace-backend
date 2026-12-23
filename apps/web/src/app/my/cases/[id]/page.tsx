'use client';

import { useQuery } from '@tanstack/react-query';
import { MessagesSquare, Pencil } from 'lucide-react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { EditChanges } from '@/components/app/edit-changes';
import { FormMessage } from '@/components/app/form';
import { LifecycleActions } from '@/components/app/lifecycle-actions';
import { RequireAuth } from '@/components/app/require-auth';
import { SightingReviewList } from '@/components/app/sighting-review-list';
import { StatusBadge } from '@/components/app/status-badge';
import { CaseGallery } from '@/components/ct/case-gallery';
import { Panel } from '@/components/ct/panel';
import { Pill, type PillTone } from '@/components/ct/pill';
import { buttonVariants } from '@/components/ui/button';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import { formatPhone, formatShortDate, humanRegion } from '@/lib/case-display';
import { humanize } from '@/lib/enums';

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

type Case = Schemas['ReporterCaseResponse'];

/** Where the case stands and what happens next, in one line each. */
function standing(c: Case): { tone: PillTone; label: string; text: string } {
  switch (c.reviewStatus) {
    case 'APPROVED':
      if (c.edit?.status === 'PENDING') {
        return { tone: 'warning', label: 'Changes in review',
          text: 'A moderator is checking your changes. Until then, people see the version below.' };
      }
      if (c.edit?.status === 'REJECTED') {
        return { tone: 'danger', label: 'Changes not accepted', text: c.edit.note ?? '' };
      }
      return { tone: 'success', label: 'Published', text: 'Anyone can see this case.' };
    case 'REJECTED':
      return { tone: 'danger', label: 'Not approved', text: 'This case was not published.' };
    case 'TAKEN_DOWN':
      return { tone: 'danger', label: 'Taken down', text: 'A moderator removed this case from public view.' };
    default:
      return { tone: 'warning', label: 'Waiting for review',
        text: 'Only you and moderators can see this until it’s approved. You can still edit it.' };
  }
}

function Rows({ items }: { items: [string, React.ReactNode][] }) {
  return (
    <dl className="divide-y divide-border">
      {items.filter(([, value]) => value).map(([label, value]) => (
        <div key={label} className="grid gap-1 px-4 py-3">
          <dt className="text-sm text-muted-foreground">{label}</dt>
          <dd className="whitespace-pre-line text-sm [overflow-wrap:anywhere]">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

function ReporterCase({ id }: { id: number }) {
  const queryKey = ['reporter-case', id];
  const query = useQuery({
    queryKey,
    queryFn: async () =>
      unwrap<Case>(
        await api.GET('/api/user/cases/{id}', { params: { path: { id } } }),
      ),
  });

  if (query.isPending) return <div className="h-60 animate-pulse rounded-2xl bg-muted" aria-busy />;
  if (query.isError) return <FormMessage error={(query.error as Error).message} />;
  const c = query.data;
  const live = c.reviewStatus === 'APPROVED';
  const editable = live || c.reviewStatus === 'SUBMITTED' || c.reviewStatus === 'UNDER_REVIEW';
  const state = standing(c);
  const priv = c.sensitiveDetails;

  return (
    <div className="max-w-5xl space-y-6">
      <nav aria-label="Breadcrumb" className="text-sm text-muted-foreground">
        <Link href="/my/cases" className="hover:text-foreground">My Cases</Link> /{' '}
        <span className="text-foreground">{c.fullName}</span>
      </nav>

      <div role="status" className="flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-2xl border border-border bg-panel px-4 py-3 text-sm">
        <Pill tone={state.tone}>{state.label}</Pill>
        <span className="min-w-0 text-text-secondary [overflow-wrap:anywhere]">{state.text}</span>
      </div>

      <div className="grid gap-6 md:grid-cols-[minmax(0,340px)_minmax(280px,1fr)] md:gap-8">
        <CaseGallery own caseId={c.id!} photoIds={c.photoIds ?? []} alt={c.fullName!} />
        <div className="space-y-4">
          <div className="space-y-2">
            <p className="text-sm text-muted-foreground">
              Case {c.id} · Submitted {formatShortDate(c.submittedAt!)}
            </p>
            <h1 className="text-3xl font-semibold [overflow-wrap:anywhere]">{c.fullName}</h1>
            <p className="text-sm text-text-secondary">
              {c.age} years old · {c.gender === 'UNKNOWN' ? 'Gender not stated' : humanize(c.gender)} ·{' '}
              {humanRegion(c.region!)} Region
            </p>
            {c.caseStatus && <StatusBadge status={c.caseStatus} />}
          </div>
          <div>
            <p className="text-sm text-muted-foreground">Last seen</p>
            <p>{formatShortDate(c.lastSeenDate!)}</p>
            <p className="[overflow-wrap:anywhere]">{c.lastSeenLocation}</p>
          </div>
          <div>
            <p className="text-sm text-muted-foreground">Phone</p>
            <ul>
              {[c.publicContactNumber!, ...(c.additionalContactNumbers ?? [])].map((n) => (
                <li key={n} className="tabular-nums">{formatPhone(n)}</li>
              ))}
            </ul>
          </div>
          <div className="flex flex-wrap gap-2 pt-1">
            {editable && (
              <Link href={`/my/cases/${c.id}/edit`} className={buttonVariants()}>
                <Pencil aria-hidden /> {c.edit?.status === 'PENDING' ? 'Edit your changes' : 'Edit case'}
              </Link>
            )}
            {/* Only approved cases have a public page. */}
            {live && (
              <Link href={`/cases/${c.id}?tab=discussion`} className={buttonVariants({ variant: 'outline' })}>
                <MessagesSquare aria-hidden /> Go to case page
              </Link>
            )}
          </div>
        </div>
      </div>

      {live && c.edit?.status === 'PENDING' && (
        <Panel title="Your changes" meta={`Sent ${formatShortDate(c.edit.submittedAt!)}`}>
          <EditChanges caseId={c.id!} current={c} currentPhotos={c.photoIds ?? []} edit={c.edit} as="reporter" />
        </Panel>
      )}

      <div className="grid items-start gap-6 md:grid-cols-2">
        <Panel title="Details">
          <Rows items={[
            ['Physical description', c.physicalDescription],
            ['Clothing', c.clothing],
            ['Circumstances', c.circumstances],
            ['Closing statement', c.closingStatement],
          ]} />
        </Panel>
        {priv && (
          <Panel title="Private details" meta="You and moderators only">
            <Rows items={[
              ['Your relationship', priv.reporterRelationship],
              ['Medical conditions', priv.medicalConditions],
              ['Known associates', priv.knownAssociates],
              ['Vehicle', priv.vehicleInfo],
              ['Social media', priv.socialMediaHandles],
            ]} />
          </Panel>
        )}
      </div>

      {/* Anything the family's case was approved for keeps its sightings readable, a takedown included. */}
      {c.approvedAt && (
        <Sightings caseId={c.id!} open={live && c.caseStatus === 'MISSING'} />
      )}
      {live && <LifecycleActions caseId={c.id!} version={c.version!} as="reporter" queryKey={queryKey} />}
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
