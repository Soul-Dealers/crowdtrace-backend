'use client';

import { ArrowLeft } from 'lucide-react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { DetailList } from '@/components/app/detail-list';
import { FormMessage } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { StatusBadge } from '@/components/app/status-badge';
import { UserActions } from '@/components/app/user-actions';
import { PageHeader } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { UserAvatar } from '@/components/ct/user-avatar';
import { buttonVariants } from '@/components/ui/button';
import { errorMessage } from '@/lib/api/client';
import { useAdminUser } from '@/lib/admin-users';
import { useSession } from '@/lib/auth';
import { formatDate, humanize } from '@/lib/enums';

function UserDetails({ id }: { id: number }) {
  const myEmail = useSession()?.email;
  const query = useAdminUser(id);
  if (query.isError) return <FormMessage error={errorMessage(query.error)} />;
  if (!query.data) return <div className="h-60 animate-pulse rounded-2xl bg-muted" aria-busy />;

  const { user, avatarSeed, badgeType, verificationRequests } = query.data;
  const email = encodeURIComponent(user.email);
  const link = buttonVariants({ size: 'sm', variant: 'outline' });
  return (
    <div className="space-y-5">
      <PageHeader
        title={
          <span className="flex items-center gap-3">
            <UserAvatar seed={avatarSeed} size="xl" />
            <span className="min-w-0 [overflow-wrap:anywhere]">{user.displayName}</span>
          </span>
        }
        actions={<UserActions user={user} myEmail={myEmail} />}
      />
      <Panel title="Account" bodyClassName="space-y-4 p-4 sm:p-5">
        <DetailList
          items={[
            ['Email', user.email],
            ['Role', humanize(user.role)],
            ['Status', <StatusBadge key="status" status={user.status} />],
            ['Badge', badgeType ? humanize(badgeType) : 'None'],
            ['Joined', formatDate(user.createdAt)],
            ['User number', `#${user.id}`],
          ]}
        />
        <div className="flex flex-wrap gap-2">
          <Link href={`/admin/cases?reporterEmail=${email}`} className={link}>Cases they reported</Link>
          <Link href={`/admin/audit?targetType=USER&targetId=${user.id}`} className={link}>Account history</Link>
          <Link href={`/admin/audit?actor=${email}`} className={link}>What they did</Link>
        </div>
      </Panel>
      <Panel title="Verification requests" bodyClassName="p-4 sm:p-5">
        {verificationRequests.length === 0 ? (
          <p className="text-sm text-muted-foreground">None.</p>
        ) : (
          <ul className="grid gap-3 text-sm">
            {verificationRequests.map((r) => (
              <li key={r.id} className="flex flex-wrap items-center gap-2">
                <StatusBadge status={r.status} />
                <span>{humanize(r.verificationType)}</span>
                <span className="text-text-secondary">{formatDate(r.createdAt)}</span>
                {(r.revocationNotes ?? r.reviewNotes) && (
                  <span className="w-full text-text-secondary [overflow-wrap:anywhere]">
                    {r.revocationNotes ?? r.reviewNotes}
                  </span>
                )}
              </li>
            ))}
          </ul>
        )}
      </Panel>
    </div>
  );
}

export default function AdminUserPage() {
  const { id } = useParams<{ id: string }>();
  return (
    <div className="space-y-4">
      <Link href="/admin/users"
        className="inline-flex items-center gap-1 text-sm text-text-secondary hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> All users
      </Link>
      <RequireAuth superAdmin><UserDetails id={Number(id)} /></RequireAuth>
    </div>
  );
}
