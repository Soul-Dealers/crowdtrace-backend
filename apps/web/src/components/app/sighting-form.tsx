'use client';

import { useEffect, useRef, useState } from 'react';
import { DateField } from '@/components/app/date-field';
import { Field, FormMessage, NativeSelect, formValues } from '@/components/app/form';
import { Pill } from '@/components/ct/pill';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { errorMessage } from '@/lib/api/client';
import { useSession } from '@/lib/auth';
import { REGIONS, humanize } from '@/lib/enums';
import {
  MAX_AREA,
  MAX_DETAILS,
  MAX_SIGHTING_PHOTOS,
  formatDayMonth,
  todayInAccra,
  useMySightings,
  useSubmitSighting,
  type SightingInput,
  ownResult,
  type OwnSighting,
} from '@/lib/sightings';
import { cn } from '@/lib/utils';

const THANKS = 'Thanks — the family and moderators will check it.';

function SightingForm({ caseId, lastSeenDate, onSent, onCancel }: {
  caseId: number;
  lastSeenDate: string;
  onSent: () => void;
  onCancel: () => void;
}) {
  const submit = useSubmitSighting(caseId);
  const [error, setError] = useState<string | null>(null);
  const today = todayInAccra();
  const ref = useRef<HTMLFormElement>(null);
  // The form opens below the case summary, out of sight on small screens.
  useEffect(() => {
    ref.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }, []);

  function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const form = e.currentTarget;
    const v = formValues(form);
    const photos = [...(form.elements.namedItem('photos') as HTMLInputElement).files!];
    if (photos.length > MAX_SIGHTING_PHOTOS) return setError(`You can attach at most ${MAX_SIGHTING_PHOTOS} photos.`);
    submit.mutate(
      {
        seenOn: v.seenOn,
        region: v.region as SightingInput['region'],
        area: v.area.trim(),
        details: v.details.trim(),
        photos,
      },
      { onSuccess: onSent, onError: (err) => setError(errorMessage(err)) },
    );
  }

  return (
    <form ref={ref} aria-label="Report a sighting" onSubmit={onSubmit}
      className="grid gap-4 rounded-2xl border border-border bg-panel p-4">
      <div>
        <h2 className="font-semibold">Report a sighting</h2>
        <p className="text-sm text-muted-foreground">
          Only the family and moderators see this. Nothing is public until they check it.
        </p>
      </div>
      <FormMessage error={error} />
      <div className="grid gap-4 sm:grid-cols-2">
        <DateField label="Date seen" name="seenOn" required min={lastSeenDate.slice(0, 10)} max={today}
          defaultValue={today} />
        <NativeSelect label="Region" name="region" options={REGIONS} format={humanize} placeholder="Select" required />
      </div>
      <Field label="Area" name="area" required maxLength={MAX_AREA} placeholder="e.g. Adum, Kumasi"
        hint="A street, landmark or neighbourhood. The family chooses what is shown publicly." />
      <div className="grid gap-1.5">
        <Label htmlFor="details">What you saw</Label>
        <Textarea id="details" name="details" required maxLength={MAX_DETAILS} rows={3}
          placeholder="What they were wearing, who they were with, which way they went" />
      </div>
      <Field label="Photos" name="photos" type="file" accept="image/jpeg,image/png" multiple className="h-auto py-2"
        hint={`Up to ${MAX_SIGHTING_PHOTOS}, JPEG or PNG. Only the family and moderators see them.`} />
      <div className="flex flex-wrap items-center gap-3">
        <Button disabled={submit.isPending}>{submit.isPending ? 'Sending…' : 'Send sighting'}</Button>
        <Button type="button" variant="ghost" onClick={onCancel} disabled={submit.isPending}>Cancel</Button>
      </div>
    </form>
  );
}

/** Your own sighting's result, in soft words. */
export function SightingResult({ sighting }: { sighting: OwnSighting }) {
  const result = ownResult(sighting);
  return <Pill tone={result.good ? 'success' : 'neutral'}>{result.text}</Pill>;
}

function MySightings({ caseId }: { caseId: number }) {
  const mine = useMySightings(caseId).data ?? [];
  if (mine.length === 0) return null;
  return (
    <div className="rounded-2xl border border-border bg-panel p-4">
      <h2 id="my-sightings" className="text-sm font-medium">Your sightings</h2>
      <ul aria-labelledby="my-sightings" className="mt-2 divide-y divide-border">
        {mine.map((s) => (
          <li key={s.id} className="flex items-center justify-between gap-3 py-2 text-sm">
            <span className="min-w-0 truncate text-text-secondary">{formatDayMonth(s.seenOn)} · {s.area}</span>
            <SightingResult sighting={s} />
          </li>
        ))}
      </ul>
    </div>
  );
}

/** After "I saw them" on the contact card: the private sighting form, the thanks, and the sender's own sightings. */
export function SightingSender({ caseId, lastSeenDate, open, onOpenChange, className }: {
  caseId: number;
  lastSeenDate: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  className?: string;
}) {
  const session = useSession();
  const [sent, setSent] = useState(false);
  if (!session) return null;
  return (
    <div className={cn('space-y-3', className)}>
      {sent && !open && <p role="status" className="text-sm text-success">{THANKS}</p>}
      {open && (
        <SightingForm caseId={caseId} lastSeenDate={lastSeenDate}
          onSent={() => { onOpenChange(false); setSent(true); }} onCancel={() => onOpenChange(false)} />
      )}
      <MySightings caseId={caseId} />
    </div>
  );
}
