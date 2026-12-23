'use client';

import { useQuery } from '@tanstack/react-query';
import Link from 'next/link';
import { useParams, useRouter, useSearchParams } from 'next/navigation';
import { useEffect, useRef, useState } from 'react';
import { SightingSender } from '@/components/app/sighting-form';
import { WithRail } from '@/components/ct/app-shell';
import { CaseContactCard } from '@/components/ct/case-contact-card';
import { CaseGallery } from '@/components/ct/case-gallery';
import { CommentComposer, CommentList } from '@/components/ct/case-discussion-thread';
import { Panel } from '@/components/ct/panel';
import { Pill, type PillTone } from '@/components/ct/pill';
import { SightingsBars } from '@/components/ct/sightings-bars';
import { ViewCount } from '@/components/ct/view-count';
import { api, errorMessage, unwrap, type Schemas } from '@/lib/api/client';
import { useSession } from '@/lib/auth';
import { useMyAvatarSeed, useTopLevelCommentCount } from '@/lib/case-comments';
import { useFollowState, useToggleFollow } from '@/lib/case-follow';
import { useRecordView } from '@/lib/case-views';
import { caseKindLabel, daysSince, formatShortDate, humanRegion } from '@/lib/case-display';
import { publicSightingLabel, usePublicSightings } from '@/lib/sightings';

type PublicCase = Schemas['PublicCaseResponse'];

const STATUS: Record<NonNullable<PublicCase['caseStatus']>, { label: string; tone: PillTone }> = {
  MISSING: { label: 'Missing', tone: 'warning' },
  FOUND_SAFE: { label: 'Found safe', tone: 'success' },
  FOUND_DECEASED: { label: 'Found deceased', tone: 'neutral' },
  CLOSED: { label: 'Closed', tone: 'neutral' },
};

function Profile({ c }: { c: PublicCase }) {
  const rows: [string, React.ReactNode][] = [
    ['Last seen', c.lastSeenDate ? formatShortDate(c.lastSeenDate) : null],
    ['Last seen at', c.lastSeenLocation],
    ['Physical description', c.physicalDescription],
    ['Clothing', c.clothing],
    ['Circumstances', c.circumstances],
    ['Published', c.approvedAt ? formatShortDate(c.approvedAt) : null],
    ['Resolved', c.resolvedAt ? formatShortDate(c.resolvedAt) : null],
  ];
  return (
    <dl className="divide-y divide-border">
      {rows.filter(([, value]) => value).map(([label, value]) => (
        <div key={label} className="grid gap-1 px-4 py-3">
          <dt className="text-sm text-muted-foreground">{label}</dt>
          <dd className="whitespace-pre-line text-sm">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

/** Guests are sent to log in; members toggle their follow or open the sighting form. */
function FollowableContactCard({ caseId, name, phones, gender, onSaw }: {
  caseId: number;
  name: string;
  phones: string[];
  gender: 'FEMALE' | 'MALE' | 'UNKNOWN';
  onSaw: () => void;
}) {
  const session = useSession();
  const router = useRouter();
  const following = useFollowState(caseId);
  const toggle = useToggleFollow(caseId);
  return (
    <CaseContactCard name={name} phones={phones} gender={gender} sharePath={`/cases/${caseId}`} className="max-w-md"
      following={following} followBusy={toggle.isPending || (!!session && following === undefined)}
      onFollow={() => (session ? toggle.mutate(!following) : router.push('/login'))}
      onSaw={() => (session ? onSaw() : router.push('/login'))} />
  );
}

/** Credible sightings only: bars by the date seen and the latest few, dates only when the family hides areas. */
function SightingsPanel({ caseId }: { caseId: number }) {
  const query = usePublicSightings(caseId);
  const data = query.data;
  return (
    <Panel title="Sightings, last 14 days" meta={<span className="text-xs">Checked sightings</span>} bodyClassName="p-4">
      <SightingsBars counts={data ? data.last14Days.map((d) => d.count) : null} />
      {data && (data.recent.length === 0 ? (
        <p className="mt-3 text-xs text-text-subtle">No checked sightings yet.</p>
      ) : (
        <ul className="mt-3 space-y-1.5 text-sm text-text-secondary">
          {data.recent.map((s, i) => <li key={`${s.seenOn}-${i}`}>{publicSightingLabel(s)}</li>)}
        </ul>
      ))}
    </Panel>
  );
}

function Discussion({ caseId, name }: { caseId: number; name: string }) {
  const session = useSession();
  const mySeed = useMyAvatarSeed();
  return (
    <div>
      {session ? (
        <div className="border-b border-border bg-panel p-4">
          <CommentComposer caseId={caseId} label="Share what you saw" avatarSeed={mySeed}
            placeholder={`Where and when did you see ${name.split(' ')[0]}?`}
            hint="Say what you saw yourself. Don’t name suspects or post anyone’s address." />
        </div>
      ) : (
        <p className="border-b border-border bg-panel p-4 text-sm text-muted-foreground">
          <Link href="/login" className="font-medium text-info hover:underline">Log in</Link> to share what you saw.
          Your display name is shown, never your email.
        </p>
      )}
      <CommentList caseId={caseId} mySeed={mySeed} empty={
        <p className="p-6 text-center text-sm text-muted-foreground">
          No tips yet. If you have seen this person, call the number above or the police now.
        </p>
      } />
    </div>
  );
}

export default function PublicCasePage() {
  const { id } = useParams<{ id: string }>();
  // ?tab=discussion comes from a reporter's case and the comment moderation queue; scroll the thread into view.
  const linked = useSearchParams().get('tab') === 'discussion';
  const discussionRef = useRef<HTMLDivElement>(null);
  const [reporting, setReporting] = useState(false);
  const commentCount = useTopLevelCommentCount(Number(id)).data;
  const query = useQuery({
    queryKey: ['public-case', id],
    queryFn: async () =>
      unwrap<PublicCase>(await api.GET('/api/public/cases/{caseId}', { params: { path: { caseId: id } } })),
  });
  const loaded = query.isSuccess;
  useRecordView(id, loaded);
  useEffect(() => {
    if (linked && loaded) discussionRef.current?.scrollIntoView({ block: 'start' });
  }, [linked, loaded]);

  if (query.isPending) return <div className="h-80 animate-pulse rounded-2xl bg-muted" aria-busy />;
  if (query.isError) {
    return (
      <div className="space-y-3 py-10 text-center">
        <p className="text-lg">This case isn’t available.</p>
        <p className="text-sm text-muted-foreground">{errorMessage(query.error)}</p>
        <Link href="/cases" className="text-info hover:underline">Browse cases</Link>
      </div>
    );
  }

  const c = query.data;
  const status = STATUS[c.caseStatus!];
  const missing = c.caseStatus === 'MISSING';
  const deceased = c.presentation === 'DECEASED_NOTICE';

  return (
    <WithRail rail={<>
      {missing && <SightingsPanel caseId={c.id!} />}
      <Panel title="Profile" className="bg-panel">
        <Profile c={c} />
      </Panel>
      <Link href="/guide" className="block px-1 text-sm text-info hover:underline">Community rules →</Link>
    </>}>
      <nav aria-label="Breadcrumb" className="mb-4 text-sm text-muted-foreground">
        <Link href="/cases" className="hover:text-foreground">Browse Cases</Link> / <span className="text-foreground">{c.fullName}</span>
      </nav>

      <div className="grid gap-6 md:grid-cols-[minmax(0,340px)_minmax(280px,1fr)] md:gap-8">
        <CaseGallery caseId={c.id!} photoIds={c.photoIds ?? []} alt={c.fullName!} />
        <div className="space-y-3">
          <p className="text-sm text-muted-foreground">{caseKindLabel(c.age!)} · Case {c.id}</p>
          <h1 className="text-3xl font-semibold">{c.fullName}</h1>
          <p className="text-sm text-text-secondary">
            {c.age} years old · {c.gender === 'UNKNOWN' ? 'Gender not stated' : c.gender === 'FEMALE' ? 'Female' : 'Male'} · {humanRegion(c.region!)} Region
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <Pill tone={status.tone}>{status.label}</Pill>
            {missing && <Pill>Day <b className="text-foreground">{daysSince(c.lastSeenDate!)}</b></Pill>}
            {c.age! < 18 && <Pill tone="danger">Under 18</Pill>}
            {!deceased && <ViewCount count={c.viewCount} className="ml-1" />}
          </div>
          {c.closingStatement && (
            <p className="rounded-xl border border-border bg-panel p-3 text-sm">{c.closingStatement}</p>
          )}
          {deceased && (
            <p className="text-sm text-muted-foreground">
              Out of respect for the family, details and the contact number are no longer shown.
            </p>
          )}
          {missing && c.publicContactNumber && (
            <FollowableContactCard caseId={c.id!} name={c.fullName!} phones={[c.publicContactNumber, ...(c.additionalContactNumbers ?? [])]}
              gender={c.gender === 'FEMALE' || c.gender === 'MALE' ? c.gender : 'UNKNOWN'}
              onSaw={() => setReporting(true)} />
          )}
        </div>
      </div>

      {missing && (
        <SightingSender caseId={c.id!} lastSeenDate={c.lastSeenDate!} open={reporting} onOpenChange={setReporting}
          className="mt-6 max-w-2xl" />
      )}

      <div ref={discussionRef} id="discussion" className="scroll-mt-4">
        <Panel className="mt-8 bg-panel" title={
          <span className="flex items-center">
            Discussions and updates
            {commentCount !== undefined && (
              <span data-testid="comment-count" aria-label={`${commentCount} comments`}
                className="ml-2 inline-grid h-5 min-w-5 place-items-center rounded-full bg-secondary px-1.5 text-xs font-normal leading-none text-text-secondary">
                {commentCount}
              </span>
            )}
          </span>
        }>
          <Discussion caseId={c.id!} name={c.fullName!} />
        </Panel>
      </div>
    </WithRail>
  );
}
