'use client';

import { Suspense } from 'react';
import { FormMessage, NativeSelect } from '@/components/app/form';
import { RequireAuth } from '@/components/app/require-auth';
import { PageHeader } from '@/components/ct/page-header';
import { Panel } from '@/components/ct/panel';
import { Pill } from '@/components/ct/pill';
import { TrendChart } from '@/components/ct/trend-chart';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  PRESETS,
  PRESET_LABELS,
  analyticsFiltersToParams,
  formatDuration,
  formatRate,
  parseAnalyticsFilters,
  rangeFor,
  useAnalytics,
  type AnalyticsFilters,
  type AnalyticsOverview,
  type AnalyticsPreset,
} from '@/lib/admin-analytics';
import { errorMessage } from '@/lib/api/client';
import { REGIONS, humanize } from '@/lib/enums';
import { useUrlFilters } from '@/lib/url-filters';

export default function AdminAnalyticsPage() {
  return (
    <div className="space-y-5">
      <PageHeader
        title="Analytics"
        description="How the platform is doing. Counts only: no names, text or personal data."
      />
      <RequireAuth admin>
        <Suspense>
          <Analytics />
        </Suspense>
      </RequireAuth>
    </div>
  );
}

const number = (n: number) => n.toLocaleString('en-US');

/** A UTC `LocalDateTime` from the API, shown in the reader's time. */
function formatWhen(value: string) {
  return new Date(`${value}Z`).toLocaleString(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });
}

/** The local calendar day of a UTC `LocalDateTime`, as `YYYY-MM-DD`. */
function localDay(value: string) {
  const d = new Date(`${value}Z`);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function Analytics() {
  const [filters, setFilters] = useUrlFilters(parseAnalyticsFilters, analyticsFiltersToParams);
  const query = useAnalytics(filters);
  const backwards =
    filters.preset === 'custom' && !!filters.from && !!filters.to && filters.from > filters.to;

  const choosePreset = (preset: AnalyticsPreset) => {
    if (preset !== 'custom') {
      setFilters({ preset, region: filters.region });
      return;
    }
    const range = rangeFor(filters, new Date());
    const lastDay = new Date(`${range.to}Z`);
    lastDay.setUTCSeconds(lastDay.getUTCSeconds() - 1);
    setFilters({
      preset,
      from: localDay(range.from),
      to: localDay(lastDay.toISOString().slice(0, 19)),
      region: filters.region,
    });
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-end gap-3">
        <NativeSelect
          label="Range"
          name="range"
          options={PRESETS}
          format={(v) => PRESET_LABELS[v as AnalyticsPreset]}
          value={filters.preset}
          onChange={(e) => choosePreset(e.target.value as AnalyticsPreset)}
        />
        {filters.preset === 'custom' && (
          <>
            <DayInput
              label="From"
              value={filters.from}
              onChange={(from) => setFilters({ ...filters, from })}
            />
            <DayInput
              label="To"
              value={filters.to}
              onChange={(to) => setFilters({ ...filters, to })}
            />
          </>
        )}
        <NativeSelect
          label="Region"
          name="region"
          options={REGIONS}
          placeholder="All regions"
          format={humanize}
          value={filters.region ?? ''}
          onChange={(e) => setFilters({ ...filters, region: e.target.value || undefined })}
        />
      </div>
      {backwards && <FormMessage error="From must be on or before To." />}
      {query.isError && <FormMessage error={errorMessage(query.error)} />}
      {!backwards && query.isPending && <p className="text-sm text-text-subtle">Loading…</p>}
      {!backwards && query.data && <Overview data={query.data} filters={filters} />}
    </div>
  );
}

function DayInput({
  label,
  value,
  onChange,
}: {
  label: string;
  value?: string;
  onChange: (v: string) => void;
}) {
  const id = `analytics-${label.toLowerCase()}`;
  return (
    <div className="grid gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      <Input
        id={id}
        type="date"
        value={value ?? ''}
        onChange={(e) => e.target.value && onChange(e.target.value)}
      />
    </div>
  );
}

function Stat({
  label,
  value,
  hint,
}: {
  label: string;
  value: React.ReactNode;
  hint?: React.ReactNode;
}) {
  return (
    <div role="group" aria-label={label} className="min-w-28 rounded-xl bg-secondary/40 px-3 py-2">
      <div className="text-xs text-text-subtle">{label}</div>
      <div data-testid="stat-value" className="text-xl font-semibold tabular-nums">
        {value}
      </div>
      {hint && <div className="text-xs text-text-subtle">{hint}</div>}
    </div>
  );
}

function Section({
  title,
  allRegions,
  children,
}: {
  title: string;
  allRegions?: boolean;
  children: React.ReactNode;
}) {
  return (
    <section aria-label={title}>
      <Panel
        title={
          <span className="inline-flex items-center gap-2">
            {title}
            {allRegions && <Pill>All regions</Pill>}
          </span>
        }
        bodyClassName="space-y-4 p-4"
      >
        {children}
      </Panel>
    </section>
  );
}

const Tiles = ({ children }: { children: React.ReactNode }) => (
  <div className="flex flex-wrap gap-2">{children}</div>
);

function Overview({ data, filters }: { data: AnalyticsOverview; filters: AnalyticsFilters }) {
  const regional = !!filters.region;
  const allRegions = regional ? 'All regions' : undefined;
  const { cases, community, notifications, retention } = data;
  const readShare =
    notifications.inApp === 0 ? null : notifications.inAppRead / notifications.inApp;
  return (
    <div className="space-y-5">
      <p className="text-sm text-text-subtle">
        {formatWhen(data.from)} – {formatWhen(data.to)} · {humanize(data.bucket)} buckets
        {data.region ? ` · ${humanize(data.region)}` : ' · All regions'}
      </p>
      <Section title="Cases">
        <Tiles>
          <Stat label="Submitted" value={number(cases.submitted)} />
          <Stat label="Approved" value={number(cases.approved)} />
          <Stat label="Rejected" value={number(cases.rejected)} />
          <Stat label="Approval rate" value={formatRate(cases.approvalRate)} />
          <Stat label="Median review" value={formatDuration(cases.medianReviewSeconds)} />
          <Stat label="p90 review" value={formatDuration(cases.p90ReviewSeconds)} />
          <Stat label="Resolved" value={number(cases.resolved)} />
          <Stat label="Taken down" value={number(cases.takenDown)} />
        </Tiles>
        <p className="text-sm text-text-secondary">
          Now: Pending {number(cases.now.pendingReview)} · Live {number(cases.now.live)} · Resolved{' '}
          {number(cases.now.resolved)} · Closed {number(cases.now.closed)} · Taken down{' '}
          {number(cases.now.takenDown)} · Rejected {number(cases.now.rejected)}
        </p>
        <TrendChart
          points={data.series}
          series={[
            { key: 'submitted', label: 'Submitted' },
            { key: 'approved', label: 'Approved' },
          ]}
        />
      </Section>
      <Section title="Community">
        <Tiles>
          <Stat label="Comments" value={number(community.comments)} />
          <Stat
            label="Reports"
            value={number(community.reports)}
            hint={
              community.reportsPer100Comments === null
                ? undefined
                : `${community.reportsPer100Comments.toFixed(1)} per 100 comments`
            }
          />
          <Stat label="Removed" value={number(community.removed)} />
          <Stat label="Reports resolved" value={number(community.reportsResolved)} />
          <Stat
            label="Median response"
            value={formatDuration(community.medianModerationResponseSeconds)}
          />
          <Stat label="Open reports now" value={number(community.openReportsNow)} />
          <Stat
            label="New follows (still following)"
            value={number(community.follows)}
            hint={`${number(community.followsNow)} now`}
          />
        </Tiles>
        <TrendChart
          points={data.series}
          series={[
            { key: 'comments', label: 'Comments' },
            { key: 'reports', label: 'Reports' },
          ]}
        />
      </Section>
      <div className="grid gap-5 lg:grid-cols-2">
        <Section title="Notifications">
          <Tiles>
            <Stat
              label="In-app"
              value={number(notifications.inApp)}
              hint={`${formatRate(readShare)} read`}
            />
            <Stat
              label="Status emails"
              value={number(notifications.statusEmailsSent)}
              hint={allRegions}
            />
            <Stat
              label="Failed deliveries"
              value={number(notifications.deliveriesFailed)}
              hint={allRegions}
            />
            <Stat
              label="Stuck deliveries"
              value={number(notifications.deliveriesPending)}
              hint={allRegions}
            />
          </Tiles>
        </Section>
        <Section title="Retention" allRegions={regional}>
          <Tiles>
            <Stat label="Runs" value={number(retention.runs)} />
            <Stat label="Succeeded" value={number(retention.succeeded)} />
            <Stat label="Failed runs" value={number(retention.failed)} />
            <Stat label="Cases cleaned" value={number(retention.casesCleaned)} />
            <Stat label="Files deleted" value={number(retention.objectsDeleted)} />
          </Tiles>
          <p className="text-sm text-text-secondary">
            {retention.lastRun
              ? `Last run ${formatWhen(retention.lastRun.finishedAt)} · ${humanize(retention.lastRun.outcome)}`
              : 'No retention run yet'}
            {(retention.casesFailed > 0 || retention.objectsFailed > 0) &&
              ` · ${number(retention.casesFailed)} cases and ${number(retention.objectsFailed)} files failed`}
          </p>
        </Section>
      </div>
    </div>
  );
}
