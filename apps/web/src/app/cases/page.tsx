'use client';

import { usePathname, useRouter, useSearchParams } from 'next/navigation';
import { Suspense } from 'react';
import { CaseSearch } from '@/components/ct/case-search';
import { CaseTile } from '@/components/ct/case-tile';
import { Segmented } from '@/components/ct/segmented';
import { errorMessage } from '@/lib/api/client';
import { humanRegion } from '@/lib/case-display';
import { CASE_STATUSES, REGIONS } from '@/lib/enums';
import { MIN_NAME_LENGTH, toTile, usePublicCases, type PublicCaseFilters } from '@/lib/public-cases';

const STATUS_OPTIONS = [
  { value: 'ALL', label: 'All' },
  { value: 'MISSING', label: 'Missing' },
  { value: 'FOUND_SAFE', label: 'Found Safe' },
  { value: 'FOUND_DECEASED', label: 'Found Deceased' },
  { value: 'CLOSED', label: 'Closed' },
] as const;

const AGES = { any: {}, child: { ageMax: 17 }, adult: { ageMin: 18 } } as const;
type AgeKey = keyof typeof AGES;

function pick<T extends readonly string[]>(values: T, raw: string | null): T[number] | undefined {
  return values.includes(raw ?? '') ? (raw as T[number]) : undefined;
}

const selectClass = 'h-9 rounded-full border border-border bg-[#191919] px-3 text-sm text-text-secondary focus:outline-none focus:ring-1 focus:ring-brand';

function BrowseCases() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();

  const status = pick(CASE_STATUSES, params.get('status'));
  const region = pick(REGIONS, params.get('region'));
  const age = (pick(['any', 'child', 'adult'] as const, params.get('age')) ?? 'any') as AgeKey;
  const name = params.get('name') ?? '';

  function update(next: Record<string, string | undefined>) {
    const query = new URLSearchParams(params);
    for (const [key, value] of Object.entries(next)) {
      if (value) query.set(key, value);
      else query.delete(key);
    }
    router.replace(`${pathname}${query.size ? `?${query}` : ''}`, { scroll: false });
  }

  // The API needs 3+ characters to search by name; shorter input is ignored rather than rejected.
  const filters: PublicCaseFilters = { status, region, ...AGES[age], name: name.trim().length >= MIN_NAME_LENGTH ? name.trim() : undefined };
  const query = usePublicCases(filters);
  const cases = query.data?.pages.flatMap((page) => page.content ?? []) ?? [];

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold sm:text-3xl">Browse Cases</h1>

      <div className="flex flex-wrap items-center gap-2 border-b border-border pb-4">
        <CaseSearch label="Search case or person" value={name} filters={{ status, region, ...AGES[age] }}
          onSearch={(next) => update({ name: next || undefined })} className="w-full sm:w-auto" boxClassName="sm:w-56" />
        <div className="max-w-full overflow-x-auto">
          <Segmented label="Case status" options={[...STATUS_OPTIONS]} value={status ?? 'ALL'}
            onChange={(value) => update({ status: value === 'ALL' ? undefined : value })} />
        </div>
        <select aria-label="Region" className={selectClass} value={region ?? ''}
          onChange={(event) => update({ region: event.target.value || undefined })}>
          <option value="">All 16 Regions</option>
          {REGIONS.map((r) => <option key={r} value={r}>{humanRegion(r)}</option>)}
        </select>
        <select aria-label="Age" className={selectClass} value={age}
          onChange={(event) => update({ age: event.target.value === 'any' ? undefined : event.target.value })}>
          <option value="any">Any Age</option>
          <option value="child">Under 18</option>
          <option value="adult">18 and over</option>
        </select>
      </div>

      {name.trim().length > 0 && name.trim().length < MIN_NAME_LENGTH && (
        <p className="text-sm text-muted-foreground">Type at least 3 characters to search by name.</p>
      )}
      {query.isError && <p className="text-sm text-destructive">{errorMessage(query.error)}</p>}
      {query.isPending && (
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-4" aria-busy>
          {Array.from({ length: 8 }, (_, i) => <div key={i} className="aspect-[5/4] animate-pulse rounded-2xl bg-muted" />)}
        </div>
      )}
      {query.isSuccess && cases.length === 0 && (
        <p className="py-10 text-center text-muted-foreground">No cases match these filters.</p>
      )}

      <ul className="grid grid-cols-2 gap-x-4 gap-y-6 lg:grid-cols-4">
        {cases.map((summary) => <li key={summary.id}><CaseTile item={toTile(summary)} /></li>)}
      </ul>

      {query.hasNextPage && (
        <div className="flex justify-center">
          <button type="button" onClick={() => query.fetchNextPage()} disabled={query.isFetchingNextPage}
            className="rounded-full border border-border px-5 py-2 text-sm text-text-secondary hover:text-foreground disabled:opacity-50">
            {query.isFetchingNextPage ? 'Loading…' : 'Load more'}
          </button>
        </div>
      )}
    </div>
  );
}

export default function BrowseCasesPage() {
  return <Suspense><BrowseCases /></Suspense>;
}
