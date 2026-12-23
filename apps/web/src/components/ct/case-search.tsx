'use client';

import { Search } from 'lucide-react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { useEffect, useId, useState, type KeyboardEvent, type ReactNode, type Ref } from 'react';
import { humanRegion } from '@/lib/case-display';
import { MIN_NAME_LENGTH, toTile, useCaseSuggestions, type PublicCaseFilters } from '@/lib/public-cases';
import { useDebounced } from '@/lib/use-debounced';
import { cn } from '@/lib/utils';
import { CasePhoto } from './case-photo';
import { caseStatusLine } from './case-tile';

// Hover only highlights: the option Enter picks is moved by the arrow keys alone.
const optionClass = 'flex items-center gap-3 rounded-lg px-2 py-1.5 text-sm hover:bg-muted';

/** Name search that suggests matching cases once typing pauses. Enter still runs the full search. */
export function CaseSearch({ label, value = '', filters, onSearch, inputRef, suffix, className, boxClassName }: {
  label: string;
  /** The search already applied, shown in the box. */
  value?: string;
  /** Suggestions are limited to cases matching these. */
  filters?: Omit<PublicCaseFilters, 'name'>;
  onSearch: (name: string) => void;
  inputRef?: Ref<HTMLInputElement>;
  suffix?: ReactNode;
  className?: string;
  boxClassName?: string;
}) {
  const router = useRouter();
  const listId = useId();
  const [draft, setDraft] = useState(value);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  useEffect(() => setDraft(value), [value]);

  const name = draft.trim();
  const settled = useDebounced(name);
  const query = useCaseSuggestions({ ...filters, name: settled }, open);
  // Results are shown only for the text in the box, never for what was typed before it.
  const cases = name === settled && name.length >= MIN_NAME_LENGTH ? query.data : undefined;
  const expanded = open && cases !== undefined && cases.length > 0;
  const optionId = (index: number) => `${listId}-${index}`;

  function close() {
    setOpen(false);
    setActive(-1);
  }

  function search() {
    close();
    onSearch(name);
  }

  function openedCase() {
    close();
    setDraft(value);
  }

  function onKeyDown(event: KeyboardEvent) {
    if (event.nativeEvent.isComposing) return;
    if (event.key === 'Escape' && open) {
      event.preventDefault();
      close();
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!expanded) return setOpen(true);
      // One position past the cases is "See all results"; -1 is the box itself.
      const positions = cases.length + 2;
      const step = event.key === 'ArrowDown' ? 1 : -1;
      setActive(((active + 1 + step + positions) % positions) - 1);
    } else if (event.key === 'Enter' && expanded && active >= 0 && active < cases.length) {
      event.preventDefault();
      router.push(`/cases/${cases[active].id}`);
      openedCase();
    }
  }

  return (
    <form role="search" className={cn('relative', className)}
      onSubmit={(event) => { event.preventDefault(); search(); }}
      onBlur={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) close(); }}>
      <label className={cn('flex h-9 items-center gap-2 rounded-full border border-border bg-muted px-3 text-sm text-muted-foreground focus-within:border-brand/60', boxClassName)}>
        <Search className="size-4" aria-hidden />
        <span className="sr-only">{label}</span>
        <input ref={inputRef} value={draft} placeholder={label} maxLength={100} autoComplete="off"
          role="combobox" aria-autocomplete="list" aria-expanded={expanded} aria-controls={expanded ? listId : undefined}
          aria-activedescendant={expanded && active >= 0 ? optionId(active) : undefined}
          onChange={(event) => { setDraft(event.target.value); setOpen(true); setActive(-1); }}
          onKeyDown={onKeyDown}
          className="min-w-0 flex-1 bg-transparent text-foreground placeholder:text-muted-foreground focus:outline-none" />
        {suffix}
      </label>

      {expanded && (
        // Keeping focus in the box stops the blur from closing the list before the click lands.
        <div id={listId} role="listbox" aria-label="Matching cases" onMouseDown={(event) => event.preventDefault()}
          className="absolute left-0 top-full z-20 mt-2 w-full rounded-xl border border-border bg-background p-1.5 shadow-xl sm:w-80">
          {cases.map((summary, index) => {
            const item = toTile(summary);
            const status = caseStatusLine(item);
            return (
              <Link key={item.id} id={optionId(index)} role="option" aria-selected={active === index} tabIndex={-1}
                href={`/cases/${item.id}`}
                // Ctrl/Cmd/Shift-click opens another tab or window, so this search stays as it is.
                onClick={(event) => { if (!event.ctrlKey && !event.metaKey && !event.shiftKey) openedCase(); }}
                className={cn(optionClass, active === index && 'bg-muted')}>
                <span aria-hidden className="shrink-0">
                  <CasePhoto caseId={item.id} photoId={item.thumbnailPhotoId} alt="" className="size-10 rounded-lg" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium text-foreground">{item.fullName}</span>
                  <span className="block truncate text-xs text-text-secondary">
                    <span className={status.className}>{status.label}</span> · {item.age} · {humanRegion(item.region)}
                  </span>
                </span>
              </Link>
            );
          })}
          <div id={optionId(cases.length)} role="option" aria-selected={active === cases.length}
            onClick={search}
            className={cn(optionClass, 'cursor-pointer text-text-secondary', active === cases.length && 'bg-muted text-foreground')}>
            <Search className="size-4 shrink-0" aria-hidden />
            <span className="truncate">See all results for “{name}”</span>
          </div>
        </div>
      )}
      <div aria-live="polite">
        {open && cases?.length === 0 && (
          <p className="absolute left-0 top-full z-20 mt-2 w-full rounded-xl border border-border bg-background p-3 text-sm text-text-secondary shadow-xl sm:w-80">
            No cases match that name.
          </p>
        )}
      </div>
    </form>
  );
}
