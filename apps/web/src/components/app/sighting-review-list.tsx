'use client';

import { ImageOff } from 'lucide-react';
import { useState } from 'react';
import { FormMessage } from '@/components/app/form';
import { Pill, type PillTone } from '@/components/ct/pill';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { errorMessage } from '@/lib/api/client';
import { formatShortDate, humanRegion, timeAgo } from '@/lib/case-display';
import {
  MAX_PUBLIC_AREA,
  SIGHTING_REASONS,
  initialPublicArea,
  reasonLabel,
  senderRecordText,
  useCaseSightings,
  useMarkSighting,
  useSetAreasHidden,
  useSightingPhoto,
  useSightingSettings,
  type Reason,
  type Reviewer,
  type Sighting,
  type Verdict,
} from '@/lib/sightings';
import { cn } from '@/lib/utils';

export function verdictLabel(s: Pick<Sighting, 'verdict' | 'publicArea' | 'reason'>): { text: string; tone: PillTone } {
  switch (s.verdict) {
    case 'CREDIBLE':
      return { text: `Marked credible · ${s.publicArea}`, tone: 'success' };
    case 'NOT_CREDIBLE':
      return { text: ['Marked not credible', reasonLabel(s.reason)].filter(Boolean).join(' · '), tone: 'neutral' };
    default:
      return { text: 'Unchecked', tone: 'warning' };
  }
}

function Photo({ caseId, sightingId, fileId, as }: { caseId: number; sightingId: number; fileId: number; as: Reviewer }) {
  const link = useSightingPhoto(caseId, sightingId, fileId, as);
  const [broken, setBroken] = useState(false);
  const box = 'size-24 overflow-hidden rounded-xl border border-border bg-muted';
  if (link.isError || broken) {
    return (
      <div className={cn(box, 'grid place-items-center p-2 text-center text-xs text-text-subtle')}>
        <span><ImageOff className="mx-auto mb-1 size-4" aria-hidden />Photo unavailable</span>
      </div>
    );
  }
  if (!link.data) return <div className={cn(box, 'animate-pulse')} aria-busy />;
  // A plain img with no referrer: the signed link is short-lived and must not leak or be cached by next/image.
  return (
    <a href={link.data} target="_blank" rel="noopener noreferrer" referrerPolicy="no-referrer" className={box}>
      <img src={link.data} alt="Sighting photo" referrerPolicy="no-referrer" className="size-full object-cover"
        onError={() => setBroken(true)} />
    </a>
  );
}

function Item({ caseId, s, as, readOnly }: { caseId: number; s: Sighting; as: Reviewer; readOnly?: boolean }) {
  const mark = useMarkSighting(caseId, as);
  const [editing, setEditing] = useState<Verdict | null>(null);
  const [reason, setReason] = useState<Reason | ''>('');
  const [publicArea, setPublicArea] = useState(() => initialPublicArea(s));
  const verdict = verdictLabel(s);
  const inputId = `public-area-${s.id}`;
  const reasonId = `reason-${s.id}`;

  function send(verdict: Verdict) {
    mark.mutate({ sightingId: s.id, verdict, publicArea, reason: reason || undefined },
      { onSuccess: () => setEditing(null) });
  }

  return (
    <li className="space-y-3 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <p className="font-medium">Seen {formatShortDate(s.seenOn)} · {s.area}</p>
          <p className="text-xs text-text-subtle">{humanRegion(s.region)} Region · sent {timeAgo(s.createdAt)}</p>
          {s.senderRecord && <p className="text-xs text-text-subtle">Sender: {senderRecordText(s.senderRecord)}</p>}
        </div>
        <Pill tone={verdict.tone}>{verdict.text}</Pill>
      </div>
      <p className="whitespace-pre-line break-words text-sm text-text-secondary">{s.details}</p>
      {s.photoFileIds.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {s.photoFileIds.map((fileId) => (
            <Photo key={fileId} caseId={caseId} sightingId={s.id} fileId={fileId} as={as} />
          ))}
        </div>
      )}
      {mark.isError && <FormMessage error={errorMessage(mark.error)} />}
      {!readOnly && (editing === 'CREDIBLE' ? (
        <form className="grid gap-2 rounded-xl border border-border p-3"
          onSubmit={(e) => { e.preventDefault(); send('CREDIBLE'); }}>
          <Label htmlFor={inputId}>Area shown publicly</Label>
          <Input id={inputId} value={publicArea} required maxLength={MAX_PUBLIC_AREA}
            onChange={(e) => setPublicArea(e.target.value)} aria-describedby={`${inputId}-hint`} />
          <p id={`${inputId}-hint`} className="text-xs text-text-subtle">
            Shown on the public case page with the date. Keep it rough: a neighbourhood or landmark, never an address.
          </p>
          <div className="flex gap-2">
            <Button size="sm" disabled={mark.isPending || !publicArea.trim()}>Mark credible</Button>
            <Button size="sm" type="button" variant="ghost" onClick={() => setEditing(null)}>Cancel</Button>
          </div>
        </form>
      ) : editing === 'NOT_CREDIBLE' ? (
        <form className="grid gap-2 rounded-xl border border-border p-3"
          onSubmit={(e) => { e.preventDefault(); send('NOT_CREDIBLE'); }}>
          <Label htmlFor={reasonId}>Reason for the sender (optional)</Label>
          <select id={reasonId} value={reason} onChange={(e) => setReason(e.target.value as Reason | '')}
            className="h-10 rounded-xl border border-border bg-muted px-3 text-sm">
            <option value="">No reason</option>
            {SIGHTING_REASONS.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
          </select>
          <div className="flex gap-2">
            <Button size="sm" disabled={mark.isPending}>Mark not credible</Button>
            <Button size="sm" type="button" variant="ghost" onClick={() => setEditing(null)}>Cancel</Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button size="sm" variant="secondary" disabled={mark.isPending}
            onClick={() => { setPublicArea(initialPublicArea(s)); setEditing('CREDIBLE'); }}>
            Credible
          </Button>
          <Button size="sm" variant="outline" disabled={mark.isPending} 
            onClick={() => { setReason(s.reason ?? ''); setEditing('NOT_CREDIBLE'); }}>
            Not credible
          </Button>
        </div>
      ))}
    </li>
  );
}

function AreasSwitch({ caseId, as }: { caseId: number; as: Reviewer }) {
  const hidden = useSightingSettings(caseId, as);
  const set = useSetAreasHidden(caseId, as);
  const on = hidden.data ?? false;
  return (
    <div className="space-y-2 border-b border-border p-4">
      <div className="flex items-start justify-between gap-4">
        <div>
          <p id={`areas-hidden-${caseId}`} className="text-sm font-medium">Hide sighting areas on the public page</p>
          <p className="text-xs text-text-subtle">The bars still count credible sightings; the list shows dates only. Senders see “Checked”, not the result.</p>
        </div>
        <button type="button" role="switch" aria-checked={on} aria-labelledby={`areas-hidden-${caseId}`}
          disabled={hidden.isPending || set.isPending} onClick={() => set.mutate(!on)}
          className={cn('relative h-6 w-11 shrink-0 rounded-full transition-colors disabled:opacity-50',
            on ? 'bg-brand' : 'bg-chip')}>
          <span className={cn('absolute left-0.5 top-0.5 size-5 rounded-full bg-white transition-transform',
            on && 'translate-x-5')} />
        </button>
      </div>
      {(set.isError || hidden.isError) && <FormMessage error={errorMessage(set.error ?? hidden.error)} />}
    </div>
  );
}

/** A case's sightings, unchecked first, with the checks and the hide-areas switch. Shared by family and moderators. */
export function SightingReviewList({ caseId, as, readOnly }: {
  caseId: number;
  as: Reviewer;
  /** The case is not open (resolved or taken down): sightings stay readable but can't be marked. */
  readOnly?: boolean;
}) {
  const sightings = useCaseSightings(caseId, as);
  const items = sightings.data ?? [];
  return (
    <div>
      {!readOnly && <AreasSwitch caseId={caseId} as={as} />}
      {readOnly && (
        <p className="border-b border-border px-4 py-3 text-sm text-muted-foreground">
          This case is closed, so its sightings can no longer be checked or shown publicly.
        </p>
      )}
      {sightings.isError && <div className="p-4"><FormMessage error={errorMessage(sightings.error)} /></div>}
      {sightings.isPending && <div className="m-4 h-24 animate-pulse rounded-xl bg-muted" aria-busy />}
      {sightings.isSuccess && items.length === 0 && (
        <p className="p-6 text-center text-sm text-muted-foreground">No sightings yet.</p>
      )}
      {items.length > 0 && (
        <ol aria-label="Sightings" className="divide-y divide-border">
          {items.map((s) => <Item key={s.id} caseId={caseId} s={s} as={as} readOnly={readOnly} />)}
        </ol>
      )}
    </div>
  );
}
