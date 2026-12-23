'use client';

import { Bell, Check, Copy, Eye, Phone } from 'lucide-react';
import { useState } from 'react';
import { formatPhone } from '@/lib/case-display';
import { cn } from '@/lib/utils';
import { copyText } from './copy-chip';
import { ShareButton } from './share-button';

const pronoun = { FEMALE: 'her', MALE: 'him', UNKNOWN: 'them' } as const;

const iconButton = 'inline-flex size-10 shrink-0 items-center justify-center rounded-lg [&_svg]:size-5';

/** One contact number with its copy icon, and a call icon on touch screens. */
function PhoneRow({ phone }: { phone: string }) {
  const [copied, setCopied] = useState(false);
  const shown = formatPhone(phone);
  return (
    <li className="flex flex-wrap items-center gap-x-2">
      <span className="select-all font-mono text-2xl md:text-xl 2xl:text-2xl font-semibold tracking-wide">{shown}</span>
      <a href={`tel:${phone.replace(/\s/g, '')}`} aria-label={`Call ${shown}`} title="Call"
        className={cn(iconButton, 'hidden bg-[#ff7a3d] text-white pointer-coarse:inline-flex')}><Phone /></a>
      <button type="button" aria-label={`Copy ${shown}`} title="Copy number"
        className={cn(iconButton, 'text-text-secondary hover:bg-white/5')}
        onClick={async () => {
          if (await copyText(phone)) {
            setCopied(true);
            setTimeout(() => setCopied(false), 1500);
          }
        }}>
        {copied ? <Check className="text-success" /> : <Copy />}
      </button>
    </li>
  );
}

/** The family's public contact numbers, the private sighting form, and icons to follow or share the case. */
export function CaseContactCard({ phones, name, gender, sharePath, following, followBusy, onFollow, onSaw, className }: {
  /** The main number first. */
  phones: string[];
  name: string;
  gender: keyof typeof pronoun;
  /** Path of the public case page. */
  sharePath: string;
  /** Whether the viewer follows the case; undefined for guests or while loading. */
  following?: boolean;
  followBusy?: boolean;
  onFollow?: () => void;
  /** Opens the private sighting form; omitted where sightings can't be sent. */
  onSaw?: () => void;
  className?: string;
}) {
  const outlined = cn(iconButton, 'border border-white/15 bg-black hover:bg-white/5');
  return (
    <section className={cn('overflow-hidden rounded-2xl border border-border bg-panel', className)}>
      <div className="px-4 pb-3 pt-4">
        <p className="text-sm text-warning">If you have seen {pronoun[gender]}, call</p>
        <ul className="mt-1 space-y-1">{phones.map((phone) => <PhoneRow key={phone} phone={phone} />)}</ul>
        <p className="mt-1 text-xs text-[#e9b9a1]/80">
          {phones.length > 1 ? 'These numbers belong' : 'This number belongs'} to the family or a contact they chose.
        </p>
      </div>
      <div className="flex items-center gap-2 border-t border-white/10 px-4 py-3">
        {onSaw && (
          <button type="button" onClick={onSaw}
            className="mr-auto inline-flex h-10 whitespace-nowrap items-center gap-2 rounded-lg bg-white px-4 text-sm font-semibold text-black [&_svg]:size-4">
            <Eye /> I saw them
          </button>
        )}
        <button type="button" onClick={onFollow} disabled={!onFollow || followBusy}
          aria-label={following ? 'Following' : 'Follow'}
          title={following ? 'Stop following this case' : 'Get notified about new tips and status changes'}
          className={cn(outlined, 'disabled:opacity-60', following && 'text-brand')}>
          <Bell className={cn(following && 'fill-current')} />
        </button>
        <ShareButton path={sharePath} text={`Have you seen ${name}?`} className={outlined} />
      </div>
    </section>
  );
}
