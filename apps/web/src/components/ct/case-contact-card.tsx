'use client';

import { Check, Copy, Eye, Link2, Phone, Plus } from 'lucide-react';
import { useState } from 'react';
import { formatPhone } from '@/lib/case-display';
import { cn } from '@/lib/utils';
import { copyText } from './copy-chip';

const pronoun = { FEMALE: 'her', MALE: 'him', UNKNOWN: 'them' } as const;

const telHref = (phone: string) => `tel:${phone.replace(/\s/g, '')}`;

function useFlash() {
  const [flashed, setFlashed] = useState<string | null>(null);
  return {
    flashed,
    async copy(key: string, text: string) {
      if (await copyText(text)) {
        setFlashed(key);
        setTimeout(() => setFlashed(null), 1500);
      }
    },
  };
}

/** The family's public contact numbers with call / copy / share / follow actions. */
export function CaseContactCard({ phones, gender, sharePath, following, followBusy, onFollow, onSaw, className }: {
  /** The main number first. */
  phones: string[];
  gender: keyof typeof pronoun;
  /** Path of the public case page; the full link is built on click so server and client render the same markup. */
  sharePath: string;
  /** Whether the viewer follows the case; undefined for guests or while loading. */
  following?: boolean;
  followBusy?: boolean;
  onFollow?: () => void;
  /** Opens the private sighting form; omitted where sightings can't be sent. */
  onSaw?: () => void;
  className?: string;
}) {
  const { flashed, copy } = useFlash();
  const icon = (key: string, Icon: typeof Copy) => flashed === key ? <Check className="text-success" /> : <Icon />;
  return (
    <section className={cn('overflow-hidden rounded-2xl border border-border bg-panel', className)}>
      <div className="px-4 pb-3 pt-4">
        <p className="text-sm text-warning">If you have seen {pronoun[gender]}, call</p>
        <ul className="mt-1 space-y-1">
          {phones.map((phone) => (
            <li key={phone} className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <span className="select-all font-mono text-2xl font-semibold tracking-wide">{formatPhone(phone)}</span>
              {phones.length > 1 && (
                <span className="flex items-center gap-1 [&_svg]:size-4">
                  <a href={telHref(phone)} aria-label={`Call ${formatPhone(phone)}`}
                    className="rounded-lg bg-[#ff7a3d] p-2 text-white sm:hidden"><Phone /></a>
                  <button type="button" onClick={() => copy(phone, phone)} aria-label={`Copy ${formatPhone(phone)}`}
                    className="rounded-lg p-2 text-info hover:bg-white/5">{icon(phone, Copy)}</button>
                </span>
              )}
            </li>
          ))}
        </ul>
      </div>
      <div className="space-y-3 border-t border-white/10 px-4 pb-4 pt-3">
        <div className="flex flex-wrap gap-2 [&_svg]:size-3.5">
          {phones.length === 1 && (
            <a href={telHref(phones[0])}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#ff7a3d] px-3 py-1.5 text-sm font-semibold text-white sm:hidden">
              <Phone /> Call
            </a>
          )}
          <button type="button" onClick={onFollow} disabled={!onFollow || followBusy} aria-pressed={following ?? false}
            title={following ? 'Stop following this case' : 'Get notified about new tips and status changes'}
            className="hidden items-center gap-1.5 rounded-lg bg-white px-3 py-1.5 text-sm font-semibold text-black disabled:opacity-60 sm:inline-flex">
            {following ? <>Following <Check /></> : <>Follow <Plus /></>}
          </button>
          {phones.length === 1 && (
            <button type="button" onClick={() => copy('number', phones[0])}
              className="inline-flex items-center gap-1.5 rounded-lg bg-info px-3 py-1.5 text-sm font-semibold text-black">
              Copy Number {icon('number', Copy)}
            </button>
          )}
          <button type="button" onClick={() => copy('link', new URL(sharePath, window.location.origin).href)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/15 bg-black px-3 py-1.5 text-sm font-semibold">
            Copy Link {icon('link', Link2)}
          </button>
          {onSaw && (
            <button type="button" onClick={onSaw}
              className="inline-flex items-center gap-1.5 rounded-lg border border-white/15 bg-black px-3 py-1.5 text-sm font-semibold">
              I saw them <Eye />
            </button>
          )}
        </div>
        <p className="text-xs text-[#e9b9a1]/80">
          {phones.length > 1 ? 'These numbers belong' : 'This number belongs'} to the family or a contact they chose. {phones.length > 1 ? 'They are' : 'It is'} not the family’s private account.
        </p>
      </div>
    </section>
  );
}
