import { useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import { REGIONS } from '@/lib/enums';

export type AnalyticsOverview = Schemas['AnalyticsOverviewResponse'];
export type AnalyticsPoint = AnalyticsOverview['series'][number];

export const PRESETS = ['7d', '30d', '90d', 'quarter', 'custom'] as const;
export type AnalyticsPreset = (typeof PRESETS)[number];
export const PRESET_LABELS: Record<AnalyticsPreset, string> = {
  '7d': 'Last 7 days',
  '30d': 'Last 30 days',
  '90d': 'Last 90 days',
  quarter: 'This quarter',
  custom: 'Custom',
};

/** Filters as they live in the page URL. `from`/`to` are plain `YYYY-MM-DD` days, both inclusive, custom only. */
export type AnalyticsFilters = {
  preset: AnalyticsPreset;
  from?: string;
  to?: string;
  region?: string;
};

const DEFAULT_PRESET: AnalyticsPreset = '30d';
const ROLLING_DAYS: Partial<Record<AnalyticsPreset, number>> = { '7d': 7, '30d': 30, '90d': 90 };
const DAY = /^\d{4}-\d{2}-\d{2}$/;

function validDay(value: string | null): value is string {
  if (value === null || !DAY.test(value)) return false;
  const [y, m, d] = value.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}

/** Reads filters from the URL; an unknown preset, an unknown region or a bad custom range falls back to defaults. */
export function parseAnalyticsFilters(params: URLSearchParams): AnalyticsFilters {
  const raw = params.get('preset');
  let preset = (PRESETS as readonly string[]).includes(raw ?? '')
    ? (raw as AnalyticsPreset)
    : DEFAULT_PRESET;
  const filters: AnalyticsFilters = { preset };
  if (preset === 'custom') {
    const from = params.get('from');
    const to = params.get('to');
    if (validDay(from) && validDay(to) && from <= to) {
      filters.from = from;
      filters.to = to;
    } else {
      preset = DEFAULT_PRESET;
      filters.preset = preset;
    }
  }
  const region = params.get('region');
  if (region && (REGIONS as readonly string[]).includes(region)) filters.region = region;
  return filters;
}

export function analyticsFiltersToParams(f: AnalyticsFilters): URLSearchParams {
  const params = new URLSearchParams();
  if (f.preset !== DEFAULT_PRESET) params.set('preset', f.preset);
  if (f.preset === 'custom' && f.from && f.to) {
    params.set('from', f.from);
    params.set('to', f.to);
  }
  if (f.region) params.set('region', f.region);
  return params;
}

const utc = (date: Date) => date.toISOString().slice(0, 19);

/** UTC midnight starting a `YYYY-MM-DD` day, plus `addDays`, as the API's `LocalDateTime`. */
function utcDayStart(day: string, addDays = 0) {
  const [y, m, d] = day.split('-').map(Number);
  return utc(new Date(Date.UTC(y, m - 1, d + addDays)));
}

/**
 * The API's `[from, to)` as UTC `LocalDateTime` strings. Rolling presets end at `now`; custom days and quarters are
 * UTC days, like the API's buckets (Ghana is UTC+0), so a range means the same everywhere it is opened.
 */
export function rangeFor(f: AnalyticsFilters, now: Date): { from: string; to: string } {
  if (f.preset === 'custom' && f.from && f.to) {
    return { from: utcDayStart(f.from), to: utcDayStart(f.to, 1) };
  }
  if (f.preset === 'quarter') {
    const quarterStart = new Date(
      Date.UTC(now.getUTCFullYear(), Math.floor(now.getUTCMonth() / 3) * 3, 1),
    );
    return { from: utc(quarterStart), to: utc(now) };
  }
  const days = ROLLING_DAYS[f.preset] ?? 30;
  return { from: utc(new Date(now.getTime() - days * 86_400_000)), to: utc(now) };
}

/** `—` for none, then minutes, hours, or days and hours. */
export function formatDuration(seconds: number | null | undefined): string {
  if (seconds === null || seconds === undefined) return '—';
  if (seconds < 3600) return `${Math.round(seconds / 60)}m`;
  const hours = Math.round(seconds / 3600);
  if (hours < 24) return `${hours}h`;
  const days = Math.floor(hours / 24);
  return hours % 24 === 0 ? `${days}d` : `${days}d ${hours % 24}h`;
}

export function formatRate(rate: number | null | undefined): string {
  return rate === null || rate === undefined ? '—' : `${Math.round(rate * 100)}%`;
}

/** The overview for the filters. The range is fixed when the filters change, so the query key stays stable. */
export function useAnalytics(f: AnalyticsFilters) {
  const { preset, from, to, region } = f;
  const range = useMemo(() => rangeFor({ preset, from, to }, new Date()), [preset, from, to]);
  return useQuery({
    queryKey: ['admin-analytics', range, region],
    enabled: range.from < range.to,
    queryFn: async () =>
      unwrap<AnalyticsOverview>(
        await api.GET('/api/v1/admin/analytics/overview', {
          params: {
            query: {
              ...range,
              region: (region ?? undefined) as NonNullable<AnalyticsOverview['region']> | undefined,
            },
          },
        }),
      ),
  });
}
