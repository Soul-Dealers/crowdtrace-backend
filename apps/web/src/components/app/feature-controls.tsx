'use client';

import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { FormMessage } from '@/components/app/form';
import { Panel } from '@/components/ct/panel';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { api, errorMessage, type Schemas } from '@/lib/api/client';
import { formatDate } from '@/lib/enums';

type Feature = Schemas['CaseFeatureResponse'];

/** Super Admin only: feature an approved missing case on the home page for 7 days, renew it, or end it. */
export function FeatureControls({ caseId, feature, queryKey }: {
  caseId: number;
  feature?: Feature | null;
  queryKey: unknown[];
}) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const path = { params: { path: { id: caseId } } };

  async function run(action: () => Promise<{ error?: unknown }>) {
    setError(null);
    const { error } = await action();
    if (error) return setError(errorMessage(error));
    await qc.invalidateQueries({ queryKey });
  }

  function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget;
    const reason = String(new FormData(form).get('featureReason') ?? '');
    run(() => api.PUT('/api/v1/admin/cases/{id}/feature', { ...path, body: { reason } })).then(() => form.reset());
  }

  return (
    <Panel title="Home page" bodyClassName="grid gap-3 p-4">
      {feature ? (
        <div className="space-y-1 text-sm" data-testid="feature-status">
          <p>Featured until <b>{formatDate(feature.expiresAt)}</b></p>
          <p className="text-text-secondary">Reason: {feature.reason}</p>
        </div>
      ) : (
        <p className="text-sm text-text-secondary">Not featured. Up to 4 cases can be featured at once, for 7 days.</p>
      )}
      <form className="grid gap-2" onSubmit={submit}>
        <Label htmlFor="featureReason">Reason (internal, never shown publicly)</Label>
        <Textarea id="featureReason" name="featureReason" maxLength={200} required />
        <div className="flex gap-2">
          <Button type="submit">{feature ? 'Renew' : 'Feature on home page'}</Button>
          {feature && (
            <Button type="button" variant="outline"
              onClick={() => run(() => api.DELETE('/api/v1/admin/cases/{id}/feature', path))}>
              Unfeature
            </Button>
          )}
        </div>
      </form>
      <FormMessage error={error} />
    </Panel>
  );
}
