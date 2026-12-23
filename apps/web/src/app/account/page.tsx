'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { DetailList } from '@/components/app/detail-list';
import { FilePicker } from '@/components/app/file-picker';
import { Field, FormMessage, NativeSelect, formValues } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { StatusBadge } from '@/components/app/status-badge';
import { PageHeader } from '@/components/ct/page-header';
import { UserAvatar } from '@/components/ct/user-avatar';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { api, errorMessage, unwrap, uploadOnce, type Schemas } from '@/lib/api/client';
import { saveSession, useSession } from '@/lib/auth';
import { fileLabel } from '@/lib/evidence';
import { VERIFICATION_TYPES, formatDate, humanize } from '@/lib/enums';

function Account() {
  const qc = useQueryClient();
  const session = useSession()!;
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  const me = useQuery({
    queryKey: ['me'],
    queryFn: async () => unwrap<Schemas['UserResponse']>(await api.GET('/api/v1/auth/me')),
  });
  const requests = useQuery({
    queryKey: ['my-verifications'],
    queryFn: async () =>
      unwrap<Schemas['VerificationRequestResponse'][]>(
        await api.GET('/api/v1/verification-requests/me'),
      ),
  });

  async function rename(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const { displayName } = formValues(e.currentTarget);
    const { error } = await api.PATCH('/api/v1/auth/profile-settings', { body: { displayName } });
    if (error) return setError(errorMessage(error));
    saveSession({ ...session, displayName });
    setNotice('Profile updated.');
    qc.invalidateQueries({ queryKey: ['me'] });
  }

  async function requestBadge(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setNotice(null);
    setSending(true);
    const form = new FormData(e.currentTarget);
    try {
      const evidenceFileId = await uploadOnce(form.get('evidence') as File, 'VERIFICATION_EVIDENCE');
      unwrap(await api.POST('/api/v1/verification-requests', {
        body: {
          verificationType: form.get('verificationType') as (typeof VERIFICATION_TYPES)[number],
          evidenceFileId,
        },
      }));
      setNotice('Verification request submitted.');
      await qc.invalidateQueries({ queryKey: ['my-verifications'] });
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setSending(false);
    }
  }

  const u = me.data;
  // One badge or waiting request at a time, so there is nothing to send until it is decided.
  const canRequest = requests.isSuccess && !requests.data.some((r) => r.status === 'PENDING' || r.status === 'APPROVED');
  return (
    <div className="grid gap-6">
      <FormMessage error={error} success={notice} />
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-3">
            {u?.avatarSeed && <UserAvatar seed={u.avatarSeed} size="xl" />}
            Profile {u?.verified && <Badge>{humanize(u.badgeType) || 'Verified'}</Badge>}
          </CardTitle>
        </CardHeader>
        <CardContent className="grid gap-6">
          {u && (
            <DetailList
              items={[
                ['Email', u.email],
                ['Role', humanize(u.role)],
                ['Status', humanize(u.accountStatus)],
                ['Joined', formatDate(u.createdAt)],
              ]}
            />
          )}
          <form onSubmit={rename} className="flex items-end gap-2">
            <Field
              label="Display name"
              name="displayName"
              defaultValue={session.displayName}
              required
            />
            <Button>Save</Button>
          </form>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Verified badge</CardTitle>
        </CardHeader>
        <CardContent className="grid gap-4">
          <ul className="grid gap-2 text-sm">
            {requests.data?.map((r) => (
              <li key={r.id} className="flex flex-wrap gap-2">
                <StatusBadge status={r.status} />
                {humanize(r.verificationType)} · {r.evidenceReference ?? fileLabel(r.evidenceContentType!)} · {formatDate(r.createdAt)}
              </li>
            ))}
          </ul>
          {requests.isError && <FormMessage error={errorMessage(requests.error)} />}
          {canRequest && (
          <form onSubmit={requestBadge} className="grid gap-4 sm:grid-cols-[auto_1fr]">
            <NativeSelect
              label="Type"
              name="verificationType"
              options={VERIFICATION_TYPES}
              format={humanize}
            />
            <FilePicker
              label="Evidence"
              name="evidence"
              accept="application/pdf,image/jpeg,image/png"
              required
              disabled={sending}
              hint="A photo of your badge, or a certificate as a PDF. Up to 10 MB; only moderators see it."
            />
            <Button disabled={sending} className="justify-self-start">{sending ? 'Sending…' : 'Request'}</Button>
          </form>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

export default function AccountPage() {
  return (
    <div className="max-w-3xl space-y-5">
      <PageHeader title="Account" />
      <RequireAuth>
        <Account />
      </RequireAuth>
    </div>
  );
}
