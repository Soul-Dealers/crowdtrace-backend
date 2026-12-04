'use client';

import Link from 'next/link';
import { usePathname, useRouter, useSearchParams } from 'next/navigation';
import { Suspense, useEffect, useRef, useState } from 'react';
import { FormMessage, NativeSelect } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { StatusBadge } from '@/components/app/status-badge';
import { PageHeader, TABLE } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { Pill } from '@/components/ct/pill';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { errorMessage } from '@/lib/api/client';
import {
  CASE_STATUSES,
  DAY_RANGES,
  DIRECTIONS,
  GENDERS,
  PARTIAL_SORTS,
  REGIONS,
  REVIEW_STATUSES,
  SORTS,
  parseCaseFilters,
  sortDate,
  toSearchParams,
  useAdminCases,
  type CaseFilters,
} from '@/lib/admin-cases';
import { isSuperAdmin, useSession } from '@/lib/auth';
import { formatShortDate } from '@/lib/case-display';
import { humanize } from '@/lib/enums';

const SORT_LABEL: Record<(typeof SORTS)[number], string> = {
  SUBMITTED: 'Submitted',
  PUBLISHED: 'Published',
  RESOLVED: 'Resolved',
  CLOSED: 'Closed',
  UPDATED: 'Last updated',
  LAST_SEEN: 'Last seen',
};

type Multi = 'reviewStatus' | 'caseStatus' | 'region' | 'gender';

function MultiPick({
  label,
  field,
  options,
  filters,
  onChange,
}: {
  label: string;
  field: Multi;
  options: readonly string[];
  filters: CaseFilters;
  onChange: (f: CaseFilters) => void;
}) {
  const chosen = filters[field];
  return (
    <fieldset className="grid gap-1.5">
      <legend className="mb-1.5 text-sm font-medium">{label}</legend>
      <div className="flex flex-wrap gap-1.5">
        {options.map((o) => {
          const on = chosen.includes(o);
          return (
            <Button
              key={o}
              type="button"
              size="sm"
              variant={on ? 'default' : 'outline'}
              aria-pressed={on}
              onClick={() =>
                onChange({
                  ...filters,
                  [field]: on ? chosen.filter((c) => c !== o) : [...chosen, o],
                })
              }
            >
              {humanize(o)}
            </Button>
          );
        })}
      </div>
    </fieldset>
  );
}

function DateRange({
  label,
  from,
  to,
  filters,
  onChange,
}: {
  label: string;
  from: keyof CaseFilters;
  to: keyof CaseFilters;
  filters: CaseFilters;
  onChange: (f: CaseFilters) => void;
}) {
  const input = (key: keyof CaseFilters, aria: string) => (
    <Input
      type="date"
      aria-label={`${label} ${aria}`}
      value={(filters[key] as string | undefined) ?? ''}
      onChange={(e) => onChange({ ...filters, [key]: e.target.value || undefined })}
    />
  );
  return (
    <div className="grid gap-1.5">
      <Label>{label}</Label>
      <div className="flex items-center gap-2">
        {input(from, 'from')}
        <span className="text-text-subtle">to</span>
        {input(to, 'to')}
      </div>
    </div>
  );
}

function TriState({
  label,
  field,
  filters,
  onChange,
}: {
  label: string;
  field: 'priorityMinor' | 'duplicateFlag';
  filters: CaseFilters;
  onChange: (f: CaseFilters) => void;
}) {
  const value = filters[field];
  return (
    <NativeSelect
      label={label}
      name={field}
      placeholder="Any"
      options={['true', 'false']}
      format={(v) => (v === 'true' ? 'Yes' : 'No')}
      value={value === undefined ? '' : String(value)}
      onChange={(e) =>
        onChange({
          ...filters,
          [field]: e.target.value === '' ? undefined : e.target.value === 'true',
        })
      }
    />
  );
}

/** Text inputs update the URL once typing pauses, so each keystroke doesn't refetch. */
function DebouncedInput({
  value,
  onCommit,
  ...props
}: Omit<React.ComponentProps<typeof Input>, 'value' | 'onChange'> & {
  value: string;
  onCommit: (value: string) => void;
}) {
  const [draft, setDraft] = useState(value);
  // The latest onCommit, read when the timer fires. Depending on onCommit itself (a new function every render)
  // would restart the timer on each unrelated render and commit late, after the user had moved on.
  const commit = useRef(onCommit);
  useEffect(() => {
    commit.current = onCommit;
  });
  useEffect(() => setDraft(value), [value]);
  useEffect(() => {
    if (draft === value) return;
    const timer = setTimeout(() => commit.current(draft), 400);
    return () => clearTimeout(timer);
  }, [draft, value]);
  return <Input {...props} value={draft} onChange={(e) => setDraft(e.target.value)} />;
}

function Filters({
  filters,
  onChange,
}: {
  filters: CaseFilters;
  onChange: (f: CaseFilters) => void;
}) {
  const superAdmin = isSuperAdmin(useSession());
  const number = (v: string) => (/^\d{1,3}$/.test(v) ? Number(v) : undefined);
  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <MultiPick
          label="Review state"
          field="reviewStatus"
          options={REVIEW_STATUSES}
          filters={filters}
          onChange={onChange}
        />
        <MultiPick
          label="Outcome"
          field="caseStatus"
          options={CASE_STATUSES}
          filters={filters}
          onChange={onChange}
        />
        <MultiPick
          label="Gender"
          field="gender"
          options={GENDERS}
          filters={filters}
          onChange={onChange}
        />
        <div className="grid grid-cols-2 gap-3">
          <TriState label="Minor" field="priorityMinor" filters={filters} onChange={onChange} />
          <TriState
            label="Possible duplicate"
            field="duplicateFlag"
            filters={filters}
            onChange={onChange}
          />
        </div>
      </div>
      <MultiPick
        label="Region"
        field="region"
        options={REGIONS}
        filters={filters}
        onChange={onChange}
      />
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {DAY_RANGES.map((r) => (
          <DateRange
            key={r}
            label={humanize(r === 'updated' ? 'last_updated' : r)}
            from={`${r}From`}
            to={`${r}To`}
            filters={filters}
            onChange={onChange}
          />
        ))}
        <DateRange
          label="Last seen"
          from="lastSeenFrom"
          to="lastSeenTo"
          filters={filters}
          onChange={onChange}
        />
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="grid gap-1.5">
          <Label htmlFor="age-min">Age from</Label>
          <Input
            id="age-min"
            type="number"
            min={0}
            max={130}
            value={filters.ageMin ?? ''}
            onChange={(e) => onChange({ ...filters, ageMin: number(e.target.value) })}
          />
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="age-max">Age to</Label>
          <Input
            id="age-max"
            type="number"
            min={0}
            max={130}
            value={filters.ageMax ?? ''}
            onChange={(e) => onChange({ ...filters, ageMax: number(e.target.value) })}
          />
        </div>
        {superAdmin && (
          <div className="grid gap-1.5 lg:col-span-2">
            <Label htmlFor="reporter-email">Reporter email</Label>
            <DebouncedInput
              id="reporter-email"
              type="email"
              placeholder="Exact email of the reporting account"
              value={filters.reporterEmail ?? ''}
              onCommit={(v) => onChange({ ...filters, reporterEmail: v.trim() || undefined })}
            />
          </div>
        )}
      </div>
    </div>
  );
}

function AllCases() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  // State is the source of truth; the URL mirrors it for bookmarks. Rebuilding from the URL on each change would
  // lose changes made faster than the router updates it.
  const [filters, setFilters] = useState(() => parseCaseFilters(params));
  const [showFilters, setShowFilters] = useState(false);
  const query = useAdminCases(filters);
  const rows = query.data?.pages.flatMap((p) => p.content ?? []) ?? [];
  const sort = filters.sort ?? 'SUBMITTED';

  const update = (next: CaseFilters) => {
    setFilters(next);
    const search = toSearchParams(next);
    router.replace(`${pathname}${search.size ? `?${search}` : ''}`, { scroll: false });
  };
  const active = toSearchParams({
    ...filters,
    sort: undefined,
    direction: undefined,
    q: undefined,
  }).size;

  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-[2fr_1fr_1fr_auto] sm:items-end">
        <div className="grid gap-1.5">
          <Label htmlFor="case-search">Find a case</Label>
          <DebouncedInput
            id="case-search"
            type="search"
            placeholder="Case number, or 3+ letters of a name"
            value={filters.q ?? ''}
            onCommit={(v) => update({ ...filters, q: v.trim() || undefined })}
          />
        </div>
        <NativeSelect
          label="Sort by"
          name="sort"
          options={SORTS}
          format={(s) => SORT_LABEL[s as keyof typeof SORT_LABEL]}
          value={sort}
          onChange={(e) => update({ ...filters, sort: e.target.value as CaseFilters['sort'] })}
        />
        <NativeSelect
          label="Order"
          name="direction"
          options={DIRECTIONS}
          format={(d) => (d === 'DESC' ? 'Newest first' : 'Oldest first')}
          value={filters.direction ?? 'DESC'}
          onChange={(e) =>
            update({ ...filters, direction: e.target.value as CaseFilters['direction'] })
          }
        />
        <Button
          variant="outline"
          aria-expanded={showFilters}
          onClick={() => setShowFilters((s) => !s)}
        >
          Filters{active > 0 ? ` (${active})` : ''}
        </Button>
      </div>
      {PARTIAL_SORTS.has(sort) && (
        <p className="text-sm text-text-secondary">
          Only cases with a {SORT_LABEL[sort].toLowerCase()} date are listed.
        </p>
      )}
      {showFilters && (
        <Panel>
          <Filters filters={filters} onChange={update} />
          {active > 0 && (
            <Button
              className="mt-4"
              variant="ghost"
              onClick={() =>
                update({
                  reviewStatus: [],
                  caseStatus: [],
                  region: [],
                  gender: [],
                  sort: filters.sort,
                  direction: filters.direction,
                  q: filters.q,
                })
              }
            >
              Clear filters
            </Button>
          )}
        </Panel>
      )}
      {query.isError && <FormMessage error={errorMessage(query.error)} />}
      {query.isSuccess && rows.length === 0 && (
        <p className="text-sm text-muted-foreground">No cases match.</p>
      )}
      {rows.length > 0 && (
        <Panel bodyClassName="overflow-x-auto">
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th>Case</th>
                <th>Name</th>
                <th>Age</th>
                <th>Region</th>
                <th>Review state</th>
                <th>Outcome</th>
                <th>{SORT_LABEL[sort]}</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id} className={TABLE.row}>
                  <td className="text-text-secondary">#{c.id}</td>
                  <td className="font-medium">
                    <Link href={`/admin/cases/${c.id}`} className="hover:underline">
                      {c.fullName}
                    </Link>
                    <span className="ml-2 inline-flex gap-1">
                      {c.priorityMinor && <Pill tone="warning">Minor</Pill>}
                      {c.duplicateFlag && <Pill>Possible duplicate</Pill>}
                    </span>
                  </td>
                  <td className="text-text-secondary">{c.age}</td>
                  <td className="text-text-secondary">{humanize(c.region)}</td>
                  <td>
                    <StatusBadge status={c.reviewStatus} />
                  </td>
                  <td>
                    {c.caseStatus ? (
                      <StatusBadge status={c.caseStatus} />
                    ) : (
                      <span className="text-text-subtle">—</span>
                    )}
                  </td>
                  <td className="text-text-secondary">{formatDay(sortDate(c, sort))}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Panel>
      )}
      {query.hasNextPage && (
        <Button
          variant="outline"
          disabled={query.isFetchingNextPage}
          onClick={() => query.fetchNextPage()}
        >
          Load more
        </Button>
      )}
    </div>
  );
}

export default function AdminCasesPage() {
  return (
    <div className="space-y-5">
      <PageHeader title="All Cases" description="Find any case, in any state." />
      <RequireAuth admin>
        <Suspense>
          <AllCases />
        </Suspense>
      </RequireAuth>
    </div>
  );
}

function formatDay(value?: string | null) {
  return value ? formatShortDate(value) : '—';
}
