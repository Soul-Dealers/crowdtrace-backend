'use client';

import Link from 'next/link';
import { usePathname, useRouter, useSearchParams } from 'next/navigation';
import { Fragment, Suspense, useEffect, useRef, useState } from 'react';
import { FormMessage, NativeSelect } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { PageHeader, TABLE } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { Pill } from '@/components/ct/pill';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  ACTOR_ROLES,
  SYSTEM,
  TARGET_TYPES,
  parseAuditFilters,
  targetHref,
  toAuditSearchParams,
  useAuditActions,
  useAuditEvents,
  type AuditFilters,
  type AuditRow,
} from '@/lib/admin-audit';
import { errorMessage } from '@/lib/api/client';
import { humanize } from '@/lib/enums';

/** API timestamps are UTC without a zone; show them in the reader's local time. */
function formatWhen(value: string) {
  return new Date(`${value}Z`).toLocaleString(undefined, {
    dateStyle: 'medium',
    timeStyle: 'medium',
  });
}

/** Commits text once typing pauses; the timer is not restarted by unrelated renders. */
function DebouncedInput({
  value,
  onCommit,
  ...props
}: Omit<React.ComponentProps<typeof Input>, 'value' | 'onChange'> & {
  value: string;
  onCommit: (value: string) => void;
}) {
  const [draft, setDraft] = useState(value);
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
  filters: AuditFilters;
  onChange: (f: AuditFilters) => void;
}) {
  const actions = useAuditActions();
  const system = filters.actor === SYSTEM;
  const id = (v: string) => (/^[1-9]\d{0,17}$/.test(v) ? Number(v) : undefined);
  return (
    <div className="space-y-4">
      <div className="grid gap-1.5">
        <Label htmlFor="audit-actions">Actions</Label>
        <select
          id="audit-actions"
          multiple
          size={6}
          className="rounded-xl border border-border bg-muted px-3 py-2 text-sm"
          value={filters.action}
          onChange={(e) =>
            onChange({ ...filters, action: [...e.target.selectedOptions].map((o) => o.value) })
          }
        >
          {(actions.data ?? []).map((a) => (
            <option key={a} value={a}>
              {a}
            </option>
          ))}
        </select>
        <p className="text-xs text-text-subtle">
          Hold Ctrl or ⌘ to choose several. None chosen means all.
        </p>
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="grid gap-1.5">
          <Label htmlFor="audit-actor">Done by (email)</Label>
          <DebouncedInput
            id="audit-actor"
            type="email"
            disabled={system}
            placeholder="Exact account email"
            value={system ? '' : (filters.actor ?? '')}
            onCommit={(v) => onChange({ ...filters, actor: v.trim() || undefined })}
          />
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={system}
              onChange={(e) =>
                onChange({ ...filters, actor: e.target.checked ? SYSTEM : undefined })
              }
            />
            Only the system (scheduled jobs, scripts)
          </label>
        </div>
        <fieldset className="grid gap-1.5">
          <legend className="mb-1.5 text-sm font-medium">Role</legend>
          <div className="flex flex-wrap gap-1.5">
            {ACTOR_ROLES.map((r) => {
              const on = filters.actorRole.includes(r);
              return (
                <Button
                  key={r}
                  type="button"
                  size="sm"
                  variant={on ? 'default' : 'outline'}
                  aria-pressed={on}
                  onClick={() =>
                    onChange({
                      ...filters,
                      actorRole: on
                        ? filters.actorRole.filter((x) => x !== r)
                        : [...filters.actorRole, r],
                    })
                  }
                >
                  {humanize(r)}
                </Button>
              );
            })}
          </div>
        </fieldset>
        <div className="grid grid-cols-2 gap-3">
          <NativeSelect
            label="Target"
            name="targetType"
            placeholder="Any"
            options={TARGET_TYPES}
            format={humanize}
            value={filters.targetType ?? ''}
            onChange={(e) =>
              onChange({
                ...filters,
                targetType: e.target.value || undefined,
                targetId: e.target.value ? filters.targetId : undefined,
              })
            }
          />
          <div className="grid gap-1.5">
            <Label htmlFor="audit-target-id">Target id</Label>
            <Input
              id="audit-target-id"
              inputMode="numeric"
              disabled={!filters.targetType}
              value={filters.targetId ?? ''}
              onChange={(e) => onChange({ ...filters, targetId: id(e.target.value) })}
            />
          </div>
        </div>
        <div className="grid gap-1.5">
          <Label>Date</Label>
          <div className="flex items-center gap-2">
            <Input
              type="date"
              aria-label="Date from"
              value={filters.from ?? ''}
              onChange={(e) => onChange({ ...filters, from: e.target.value || undefined })}
            />
            <span className="text-text-subtle">to</span>
            <Input
              type="date"
              aria-label="Date to"
              value={filters.to ?? ''}
              onChange={(e) => onChange({ ...filters, to: e.target.value || undefined })}
            />
          </div>
        </div>
      </div>
    </div>
  );
}

function Target({ row }: { row: AuditRow }) {
  const label = `${humanize(row.targetType)} #${row.targetId}`;
  const href = targetHref(row, row.targetEmail ?? undefined);
  return href ? (
    <Link href={href} className="hover:underline">
      {label}
    </Link>
  ) : (
    <span>{label}</span>
  );
}

function Details({ row }: { row: AuditRow }) {
  const entries = Object.entries(row.metadata ?? {});
  return (
    <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-[max-content_1fr]">
      {entries.map(([key, value]) => (
        <Fragment key={key}>
          <dt className="text-text-subtle">{key}</dt>
          <dd className="break-all">{typeof value === 'string' ? value : JSON.stringify(value)}</dd>
        </Fragment>
      ))}
      <dt className="text-text-subtle">Event id</dt>
      <dd>{row.id}</dd>
      {row.correlationId && (
        <>
          <dt className="text-text-subtle">Request id</dt>
          <dd className="break-all">{row.correlationId}</dd>
        </>
      )}
      {entries.length === 0 && (
        <dd className="text-text-subtle sm:col-span-2">No further details recorded.</dd>
      )}
    </dl>
  );
}

function AuditLog() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  // State is the source of truth; the URL mirrors it for bookmarks and links from other pages.
  const [filters, setFilters] = useState(() => parseAuditFilters(params));
  const [showFilters, setShowFilters] = useState(false);
  const [open, setOpen] = useState<number>();
  const query = useAuditEvents(filters);
  const rows = query.data?.pages.flatMap((p) => p.content ?? []) ?? [];

  const update = (next: AuditFilters) => {
    setFilters(next);
    const search = toAuditSearchParams(next);
    router.replace(`${pathname}${search.size ? `?${search}` : ''}`, { scroll: false });
  };
  const active = toAuditSearchParams(filters).size;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <Button
          variant="outline"
          aria-expanded={showFilters}
          onClick={() => setShowFilters((s) => !s)}
        >
          Filters{active > 0 ? ` (${active})` : ''}
        </Button>
        {filters.caseId && (
          <Pill tone="brand">
            History of{' '}
            <Link href={`/admin/cases/${filters.caseId}`} className="underline">
              case #{filters.caseId}
            </Link>
            , including its files
          </Pill>
        )}
        {active > 0 && (
          <Button variant="ghost" onClick={() => update({ action: [], actorRole: [] })}>
            Clear filters
          </Button>
        )}
      </div>
      {showFilters && (
        <Panel>
          <Filters filters={filters} onChange={update} />
        </Panel>
      )}
      {query.isError && <FormMessage error={errorMessage(query.error)} />}
      {query.isSuccess && rows.length === 0 && (
        <p className="text-sm text-muted-foreground">No events match.</p>
      )}
      {rows.length > 0 && (
        <Panel bodyClassName="overflow-x-auto">
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th>When</th>
                <th>Who</th>
                <th>Action</th>
                <th>Target</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <Fragment key={row.id}>
                  <tr className={TABLE.row}>
                    <td className="whitespace-nowrap text-text-secondary">
                      {formatWhen(row.occurredAt)}
                    </td>
                    <td>
                      <span className="block">{row.actorEmail ?? 'System'}</span>
                      <span className="text-xs text-text-subtle">{humanize(row.actorRole)}</span>
                    </td>
                    <td className="font-medium">
                      {row.action}
                      {row.correctedBy && (
                        <Link href={`/admin/audit?id=${row.correctedBy}`} className="ml-2">
                          <Pill tone="warning">Corrected</Pill>
                        </Link>
                      )}
                    </td>
                    <td className="text-text-secondary">
                      <Target row={row} />
                    </td>
                    <td className="text-right">
                      <Button
                        size="sm"
                        variant="ghost"
                        aria-expanded={open === row.id}
                        onClick={() => setOpen(open === row.id ? undefined : row.id)}
                      >
                        {open === row.id ? 'Hide' : 'Details'}
                      </Button>
                    </td>
                  </tr>
                  {open === row.id && (
                    <tr className="border-b border-border bg-white/[0.02]">
                      <td colSpan={5} className="px-4 py-3">
                        <Details row={row} />
                      </td>
                    </tr>
                  )}
                </Fragment>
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

export default function AdminAuditPage() {
  return (
    <div className="space-y-5">
      <PageHeader title="Audit Log" description="Every recorded action, newest first. Read-only." />
      <RequireAuth superAdmin>
        <Suspense>
          <AuditLog />
        </Suspense>
      </RequireAuth>
    </div>
  );
}
