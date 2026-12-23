'use client';

import { Plus } from 'lucide-react';
import { useState } from 'react';
import { DateField } from '@/components/app/date-field';
import { Field, NativeSelect } from '@/components/app/form';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import type { Schemas } from '@/lib/api/client';
import { phoneDigits } from '@/lib/case-display';
import { GENDERS, REGIONS, humanize } from '@/lib/enums';

function Area({ label, name, ...props }: React.ComponentProps<typeof Textarea> & { label: string; name: string }) {
  return (
    <div className="grid gap-1.5">
      <Label htmlFor={name}>{label}</Label>
      <Textarea id={name} name={name} {...props} />
    </div>
  );
}

/** The API takes up to two public numbers beside the main one. */
const EXTRA_NUMBERS = ['contactNumber2', 'contactNumber3'];

function PhoneField(
  props: Pick<React.ComponentProps<typeof Field>, 'label' | 'name' | 'hint' | 'required' | 'defaultValue'>,
) {
  return (
    <Field
      type="tel"
      inputMode="numeric"
      placeholder="0240000000"
      pattern="0[0-9]{9}"
      title="A 10-digit Ghana number starting with 0, e.g. 0240000000"
      onInput={(e) => {
        const input = e.currentTarget;
        const kept = phoneDigits(input.value);
        if (kept !== input.value) input.value = kept;
      }}
      {...props}
    />
  );
}

/** A case's public details, as both the report form and the edit form ask for them. */
export type PublicDetails = Pick<
  Schemas['CaseSubmissionRequest'],
  | 'fullName' | 'age' | 'gender' | 'lastSeenDate' | 'region' | 'lastSeenLocation' | 'physicalDescription'
  | 'clothing' | 'circumstances' | 'publicContactNumber' | 'additionalContactNumbers'
>;

/** Reads what CaseFields collected out of formValues(). */
export function publicDetails(v: Record<string, string>): PublicDetails {
  return {
    fullName: v.fullName,
    age: Number(v.age),
    gender: v.gender as PublicDetails['gender'],
    lastSeenDate: v.lastSeenDate,
    region: v.region as PublicDetails['region'],
    lastSeenLocation: v.lastSeenLocation,
    physicalDescription: v.physicalDescription,
    clothing: v.clothing,
    circumstances: v.circumstances,
    publicContactNumber: v.publicContactNumber,
    additionalContactNumbers: EXTRA_NUMBERS.map((name) => v[name]).filter(Boolean),
  };
}

type Defaults = { [K in keyof PublicDetails]?: PublicDetails[K] | string | null };

export function CaseFields({ defaults: d = {} }: { defaults?: Defaults }) {
  const extras = (d.additionalContactNumbers ?? []) as string[];
  const [extraNumbers, setExtraNumbers] = useState(extras.length);
  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Full name" name="fullName" required defaultValue={d.fullName ?? undefined} />
        <Field label="Age" name="age" type="number" min={0} max={130} required defaultValue={d.age ?? undefined} />
        <NativeSelect label="Gender" name="gender" options={GENDERS} format={humanize} placeholder="Select" required
          defaultValue={d.gender ?? undefined} />
        <NativeSelect label="Region" name="region" options={REGIONS} format={humanize} placeholder="Select" required
          defaultValue={d.region ?? undefined} />
        <DateField label="Last seen date" name="lastSeenDate" required defaultValue={d.lastSeenDate ?? undefined}
          max={new Date().toISOString().slice(0, 10)} />
        <Field label="Last seen location" name="lastSeenLocation" placeholder="e.g. Kaneshie Market, Accra" required
          defaultValue={d.lastSeenLocation ?? undefined} />
        <div className="grid content-start gap-3">
          <PhoneField label="Public contact number" name="publicContactNumber" required
            hint="People with information will call this number."
            defaultValue={phoneDigits(d.publicContactNumber ?? '')} />
          {EXTRA_NUMBERS.slice(0, extraNumbers).map((name, i) => (
            <PhoneField key={name} label={`Contact number ${i + 2} (optional)`} name={name}
              defaultValue={phoneDigits(extras[i] ?? '')} />
          ))}
          {extraNumbers < EXTRA_NUMBERS.length && (
            <Button type="button" variant="ghost" className="justify-self-start"
              onClick={() => setExtraNumbers(extraNumbers + 1)}>
              <Plus aria-hidden /> Add another number
            </Button>
          )}
        </div>
      </div>
      <div className="mt-4 grid gap-4">
        <Area label="Physical description" name="physicalDescription" required
          placeholder="Height, build, hair, distinguishing marks" defaultValue={d.physicalDescription ?? undefined} />
        <Area label="Clothing when last seen" name="clothing" required defaultValue={d.clothing ?? undefined} />
        <Area label="What happened" name="circumstances" required
          placeholder="Where they were going, who they were with" defaultValue={d.circumstances ?? undefined} />
      </div>
    </>
  );
}
