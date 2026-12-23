'use client';

import { Check, Link2, MessageCircle, MessageSquareText, Share2, X } from 'lucide-react';
import { useRef, useState } from 'react';
import { copyText } from './copy-chip';

const row = 'flex w-full items-center gap-3 rounded-xl px-3 py-3 text-left text-sm font-medium hover:bg-white/5 [&_svg]:size-5';

/** Share icon that opens a sheet (centred from sm up): copy the link, or send it by WhatsApp or SMS. */
export function ShareButton({ path, text, className }: {
  /** Site path to share; the full link is built on open so server and client render the same markup. */
  path: string;
  /** Sent before the link in messages. */
  text: string;
  className?: string;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [url, setUrl] = useState('');
  const [copied, setCopied] = useState(false);
  const message = encodeURIComponent(`${text} ${url}`);
  const close = () => dialog.current?.close();
  return (
    <>
      <button type="button" aria-label="Share" title="Share" aria-haspopup="dialog" className={className}
        onClick={() => {
          setUrl(new URL(path, window.location.origin).href);
          setCopied(false);
          dialog.current?.showModal();
        }}>
        <Share2 />
      </button>
      {/* A click on the dialog itself, not its content, is a click on the backdrop. */}
      <dialog ref={dialog} aria-label="Share this case" onClick={(e) => { if (e.target === e.currentTarget) close(); }}
        className="m-0 mt-auto w-full max-w-none rounded-t-2xl border border-border bg-panel p-0 text-foreground backdrop:bg-black/70 sm:m-auto sm:w-80 sm:rounded-2xl">
        <div className="p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))]">
          <div className="flex items-center justify-between pb-1 pl-3">
            <h2 className="font-semibold">Share</h2>
            <button type="button" onClick={close} aria-label="Close" className="rounded-lg p-2 text-text-secondary hover:bg-white/5 [&_svg]:size-5">
              <X />
            </button>
          </div>
          <button type="button" className={row} onClick={async () => { if (await copyText(url)) setCopied(true); }}>
            {copied ? <><Check className="text-success" /> Link copied</> : <><Link2 /> Copy link</>}
          </button>
          <a className={row} href={`https://wa.me/?text=${message}`} target="_blank" rel="noopener noreferrer" onClick={close}>
            <MessageCircle /> WhatsApp
          </a>
          {/* "?&" rather than "?": some iPhones only fill in the message with the "&". */}
          <a className={`${row} hidden pointer-coarse:flex`} href={`sms:?&body=${message}`} onClick={close}>
            <MessageSquareText /> SMS
          </a>
        </div>
      </dialog>
    </>
  );
}
