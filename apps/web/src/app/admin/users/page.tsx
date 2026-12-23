'use client';

import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { Suspense, useEffect, useState } from 'react';
import { FormMessage, NativeSelect } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { StatusBadge } from '@/components/app/status-badge';
import { UserActions } from '@/components/app/user-actions';
import { PageHeader, TABLE } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { errorMessage } from '@/lib/api/client';
import { useAdminUsers, type UserFilters } from '@/lib/admin-users';
import { useSession } from '@/lib/auth';
import { formatDate, humanize } from '@/lib/enums';
import { cn } from '@/lib/utils';

const ROLES = ['REGISTERED_USER', 'MODERATOR', 'SUPER_ADMIN'] as const;
const STATUSES = ['ACTIVE', 'PENDING_VERIFICATION', 'SUSPENDED', 'INACTIVE', 'DEACTIVATED'] as const;

/** Waits for typing to pause so each keystroke doesn't fetch. */
function useDebounced(value: string, ms = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return debounced;
}

function Users() {
  const myEmail = useSession()?.email;
  const [role, setRole] = useState<UserFilters['role']>();
  const [status, setStatus] = useState<UserFilters['status']>();
  // Links from the audit log open this page with ?q=<email>.
  const initialSearch = useSearchParams().get('q') ?? '';
  const [search, setSearch] = useState(initialSearch);
  const q = useDebounced(search.trim());
  const query = useAdminUsers({ role, status, q });
  const rows = query.data?.pages.flatMap((p) => p.content ?? []) ?? [];

  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-3">
        <div className="grid gap-1.5">
          <Label htmlFor="user-search">Search users</Label>
          <Input
            id="user-search"
            type="search"
            placeholder="Email or name starts with…"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <NativeSelect
          label="Role"
          name="role"
          placeholder="All roles"
          options={ROLES}
          format={humanize}
          value={role ?? ''}
          onChange={(e) => setRole((e.target.value || undefined) as UserFilters['role'])}
        />
        <NativeSelect
          label="Status"
          name="status"
          placeholder="All statuses"
          options={STATUSES}
          format={humanize}
          value={status ?? ''}
          onChange={(e) => setStatus((e.target.value || undefined) as UserFilters['status'])}
        />
      </div>
      {query.isError && <FormMessage error={errorMessage(query.error)} />}
      {query.isSuccess && rows.length === 0 && (
        <p className="text-sm text-muted-foreground">No users match.</p>
      )}
      {rows.length > 0 && (
        <Panel bodyClassName="overflow-x-auto">
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th>Name</th>
                <th>Email</th>
                <th>Role</th>
                <th>Status</th>
                <th>Joined</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((u) => (
                <tr key={u.id} className={cn(TABLE.row, TABLE.clickableRow)}>
                  <td className="font-medium">
                    <Link href={`/admin/users/${u.id}`} className={TABLE.rowTarget}>{u.displayName}</Link>
                  </td>
                  <td className="text-text-secondary">{u.email}</td>
                  <td className="text-text-secondary">{humanize(u.role)}</td>
                  <td>
                    <StatusBadge status={u.status} />
                  </td>
                  <td className="text-text-secondary">{formatDate(u.createdAt)}</td>
                  <td>
                    <div className={TABLE.rowControl}><UserActions user={u} myEmail={myEmail} /></div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Panel>
      )}
      {query.hasNextPage && (
        <Button variant="outline" disabled={query.isFetchingNextPage} onClick={() => query.fetchNextPage()}>
          Load more
        </Button>
      )}
    </div>
  );
}

export default function AdminUsersPage() {
  return (
    <div className="space-y-5">
      <PageHeader title="Users" />
      <RequireAuth superAdmin>
        <Suspense>
          <Users />
        </Suspense>
      </RequireAuth>
    </div>
  );
}
