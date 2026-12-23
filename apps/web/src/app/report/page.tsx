'use client';

import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { CaseFields, publicDetails } from '@/components/app/case-fields';
import { Field, FormMessage, formValues } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { Button } from '@/components/ui/button';
import { WithRail } from '@/components/ct/app-shell';
import { EmergencyCard } from '@/components/ct/emergency-card';
import { Panel } from '@/components/ct/panel';
import { api, errorMessage, uploadCaseFile, unwrap, type Schemas } from '@/lib/api/client';

const CONSENT_VERSION = process.env.NEXT_PUBLIC_CONSENT_VERSION ?? 'v1';

function ReportForm() {
  const router = useRouter();
  const [error, setError] = useState<string | null>(null);
  const [step, setStep] = useState<string | null>(null);

  async function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const form = e.currentTarget;
    const v = formValues(form);
    const reports = (form.elements.namedItem('reports') as HTMLInputElement).files!;
    const photos = (form.elements.namedItem('photos') as HTMLInputElement).files!;
    if (photos.length > 5) return setError('You can attach at most 5 photos.');

    try {
      setStep('Uploading files…');
      const reportFileIds = await Promise.all(
        [...reports].map((f) => uploadCaseFile(f, 'REPORT').then((r) => r.id!)),
      );
      const photoFileIds = await Promise.all(
        [...photos].map((f) => uploadCaseFile(f, 'PHOTO').then((r) => r.id!)),
      );

      setStep('Submitting case…');
      const res = await api.POST('/api/user/cases', {
        body: {
          ...publicDetails(v),
          sensitiveDetails: {
            reporterRelationship: v.reporterRelationship,
            medicalConditions: v.medicalConditions || undefined,
            knownAssociates: v.knownAssociates || undefined,
            vehicleInfo: v.vehicleInfo || undefined,
            socialMediaHandles: v.socialMediaHandles || undefined,
          },
          consent: { accepted: true, version: CONSENT_VERSION, source: 'WEB' },
          reportFileIds,
          photoFileIds,
        },
      });
      const created = unwrap<Schemas['CaseSubmissionResponse']>(res);
      router.push(`/my/cases/${created.caseId}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : errorMessage(err));
    } finally {
      setStep(null);
    }
  }

  return (
    <form onSubmit={onSubmit} className="grid gap-5">
      <FormMessage error={error} />
      <Section
        n={1}
        title="Who is missing"
        note="Public once approved."
      >
        <CaseFields />
      </Section>

      <Section n={2} title="Private details" note="Only moderators reviewing the case see these.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field
            label="Your relationship to them"
            name="reporterRelationship"
            placeholder="e.g. Mother"
            required
          />
          <Field label="Medical conditions" name="medicalConditions" />
          <Field label="Known associates" name="knownAssociates" />
          <Field label="Vehicle info" name="vehicleInfo" />
          <Field label="Social media handles" name="socialMediaHandles" />
        </div>
      </Section>

      <Section n={3} title="Documents and photos">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field
            label="Police report"
            name="reports"
            type="file"
            accept="application/pdf,image/jpeg"
            multiple
            required
            className="h-auto py-2"
            hint="PDF or JPEG. Required; reviewers only."
          />
          <Field
            label="Photos"
            name="photos"
            type="file"
            accept="image/*"
            multiple
            className="h-auto py-2"
            hint="Up to 5. Location and device data are removed."
          />
        </div>
        <label className="mt-5 flex items-start gap-3 rounded-xl border border-border bg-muted p-3.5 text-sm text-text-secondary">
          <input type="checkbox" required className="mt-0.5 size-4 accent-brand" />I consent to
          LastSeen processing the sensitive details above for case review.
        </label>
      </Section>

      <div className="flex flex-wrap items-center gap-3">
        <Button size="lg" disabled={!!step}>
          {step ?? 'Submit for review'}
        </Button>
        <span className="text-sm text-text-subtle">
          Nothing is public until a moderator approves it. They may contact you first.
        </span>
      </div>
    </form>
  );
}

function Section({
  n,
  title,
  note,
  children,
}: {
  n: number;
  title: string;
  note?: string;
  children: React.ReactNode;
}) {
  return (
    <Panel
      title={
        <span className="flex items-center gap-2.5">
          <span className="flex size-6 items-center justify-center rounded-full bg-chip font-mono text-xs">
            {n}
          </span>
          {title}
        </span>
      }
      meta={note && <span className="hidden sm:inline">{note}</span>}
      bodyClassName="p-4 sm:p-5"
    >
      {note && <p className="mb-4 text-sm text-muted-foreground sm:hidden">{note}</p>}
      {children}
    </Panel>
  );
}

export default function ReportPage() {
  return (
    <div className="space-y-5">
      <header>
        <h1 className="text-2xl font-semibold sm:text-3xl">Report a missing person</h1>
        <p className="text-muted-foreground">
          Have the police report ready.
        </p>
      </header>
      <WithRail
        rail={<EmergencyCard />}
      >
        <RequireAuth>
          <ReportForm />
        </RequireAuth>
      </WithRail>
    </div>
  );
}
