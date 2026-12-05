import { describe, expect, it } from 'vitest';
import { localDayStartUtc } from '@/lib/admin-cases';
import {
  analyticsFiltersToParams,
  formatDuration,
  formatRate,
  parseAnalyticsFilters,
  rangeFor,
  type AnalyticsFilters,
} from '@/lib/admin-analytics';

const roundTrip = (f: AnalyticsFilters) => parseAnalyticsFilters(analyticsFiltersToParams(f));

describe('analytics filters', () => {
  it('round-trips presets, custom days and region through the URL', () => {
    expect(roundTrip({ preset: '90d', region: 'VOLTA' })).toEqual({
      preset: '90d',
      region: 'VOLTA',
    });
    expect(roundTrip({ preset: 'quarter' })).toEqual({ preset: 'quarter' });
    expect(roundTrip({ preset: 'custom', from: '2026-10-01', to: '2026-10-31' })).toEqual({
      preset: 'custom',
      from: '2026-10-01',
      to: '2026-10-31',
    });
  });

  it('defaults to the last 30 days with no region', () => {
    expect(parseAnalyticsFilters(new URLSearchParams())).toEqual({ preset: '30d' });
    expect(analyticsFiltersToParams({ preset: '30d' }).toString()).toBe('');
  });

  it('drops malformed dates, unknown presets and unknown regions', () => {
    expect(parseAnalyticsFilters(new URLSearchParams('preset=year&region=ATLANTIS'))).toEqual({
      preset: '30d',
    });
    expect(
      parseAnalyticsFilters(new URLSearchParams('preset=custom&from=2026-13-01&to=2026-10-31')),
    ).toEqual({ preset: '30d' });
    expect(
      parseAnalyticsFilters(new URLSearchParams('preset=custom&from=2026-11-01&to=2026-10-31')),
    ).toEqual({ preset: '30d' });
    expect(parseAnalyticsFilters(new URLSearchParams('preset=7d&from=2026-10-01'))).toEqual({
      preset: '7d',
    });
  });
});

describe('rangeFor', () => {
  const now = new Date('2026-12-05T10:15:00Z');

  it('ends a rolling preset exactly at now', () => {
    expect(rangeFor({ preset: '7d' }, now)).toEqual({
      from: '2026-11-28T10:15:00',
      to: '2026-12-05T10:15:00',
    });
    expect(rangeFor({ preset: '90d' }, now).from).toBe('2026-09-06T10:15:00');
  });

  it('starts this quarter on its first local day', () => {
    expect(rangeFor({ preset: 'quarter' }, now)).toEqual({
      from: localDayStartUtc('2026-10-01'),
      to: '2026-12-05T10:15:00',
    });
  });

  it('covers whole local days for a custom range, the end day included', () => {
    expect(rangeFor({ preset: 'custom', from: '2026-10-01', to: '2026-10-31' }, now)).toEqual({
      from: localDayStartUtc('2026-10-01'),
      to: localDayStartUtc('2026-11-01'),
    });
  });
});

describe('formatting', () => {
  it('shows durations in minutes, hours or days and hours', () => {
    expect([null, 1800, 21600, 100800].map(formatDuration)).toEqual(['—', '30m', '6h', '1d 4h']);
    expect(formatDuration(86400)).toBe('1d');
  });

  it('shows rates as whole percentages', () => {
    expect(formatRate(null)).toBe('—');
    expect(formatRate(0.93)).toBe('93%');
    expect(formatRate(1)).toBe('100%');
  });
});
