import { useInfiniteQuery } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/lib/api/client';

export type AdminCaseRow = Schemas['AdminCaseListItem'];

export const SORTS = [
  'SUBMITTED',
  'PUBLISHED',
  'RESOLVED',
  'CLOSED',
  'UPDATED',
  'LAST_SEEN',
] as const;
export const DIRECTIONS = ['DESC', 'ASC'] as const;
export const REVIEW_STATUSES = [
  'SUBMITTED',
  'UNDER_REVIEW',
  'APPROVED',
  'REJECTED',
  'TAKEN_DOWN',
] as const;
export const CASE_STATUSES = ['MISSING', 'FOUND_SAFE', 'FOUND_DECEASED', 'CLOSED'] as const;
export const GENDERS = ['MALE', 'FEMALE', 'UNKNOWN'] as const;
export const REGIONS = [
  'AHAFO',
  'ASHANTI',
  'BONO',
  'BONO_EAST',
  'CENTRAL',
  'EASTERN',
  'GREATER_ACCRA',
  'NORTH_EAST',
  'NORTHERN',
  'OTI',
  'SAVANNAH',
  'UPPER_EAST',
  'UPPER_WEST',
  'VOLTA',
  'WESTERN',
  'WESTERN_NORTH',
] as const;

/** Sorts on a date only some cases have; the table then lists just those cases. */
export const PARTIAL_SORTS: ReadonlySet<Sort> = new Set(['PUBLISHED', 'RESOLVED', 'CLOSED']);

/** The timestamp ranges, each picked as whole days in the browser's time zone. */
export const DAY_RANGES = ['submitted', 'published', 'resolved', 'closed', 'updated'] as const;

type Sort = (typeof SORTS)[number];
type DayRange = (typeof DAY_RANGES)[number];
type DayRangeKey = `${DayRange}From` | `${DayRange}To`;

/** Filters as they live in the page URL. Every date is a plain `YYYY-MM-DD`. */
export type CaseFilters = {
  sort?: Sort;
  direction?: (typeof DIRECTIONS)[number];
  reviewStatus: string[];
  caseStatus: string[];
  region: string[];
  gender: string[];
  priorityMinor?: boolean;
  duplicateFlag?: boolean;
  ageMin?: number;
  ageMax?: number;
  lastSeenFrom?: string;
  lastSeenTo?: string;
  q?: string;
  reporterEmail?: string;
} & Partial<Record<DayRangeKey, string>>;

const MULTI = {
  reviewStatus: REVIEW_STATUSES,
  caseStatus: CASE_STATUSES,
  region: REGIONS,
  gender: GENDERS,
} as const;
const DAY_KEYS = DAY_RANGES.flatMap((r) => [`${r}From`, `${r}To`] as DayRangeKey[]);
const DATE = /^\d{4}-\d{2}-\d{2}$/;

function oneOf<T extends string>(values: readonly T[], value: string | null): T | undefined {
  return values.find((v) => v === value);
}

function bool(value: string | null) {
  return value === 'true' ? true : value === 'false' ? false : undefined;
}

function age(value: string | null) {
  if (value === null || !/^\d{1,3}$/.test(value)) return undefined;
  const n = Number(value);
  return n <= 130 ? n : undefined;
}

function day(value: string | null) {
  return value !== null && DATE.test(value) ? value : undefined;
}

/** Reads filters from the URL, dropping anything unknown or malformed. */
export function parseCaseFilters(params: URLSearchParams): CaseFilters {
  const f: CaseFilters = { reviewStatus: [], caseStatus: [], region: [], gender: [] };
  for (const key of Object.keys(MULTI) as (keyof typeof MULTI)[]) {
    f[key] = params.getAll(key).filter((v) => (MULTI[key] as readonly string[]).includes(v));
  }
  const set = <K extends keyof CaseFilters>(key: K, value: CaseFilters[K] | undefined) => {
    if (value !== undefined) f[key] = value;
  };
  set('sort', oneOf(SORTS, params.get('sort')));
  set('direction', oneOf(DIRECTIONS, params.get('direction')));
  set('priorityMinor', bool(params.get('priorityMinor')));
  set('duplicateFlag', bool(params.get('duplicateFlag')));
  set('ageMin', age(params.get('ageMin')));
  set('ageMax', age(params.get('ageMax')));
  set('lastSeenFrom', day(params.get('lastSeenFrom')));
  set('lastSeenTo', day(params.get('lastSeenTo')));
  for (const key of DAY_KEYS) set(key, day(params.get(key)));
  set('q', params.get('q')?.trim() || undefined);
  set('reporterEmail', params.get('reporterEmail')?.trim() || undefined);
  return f;
}

/** Writes filters to the URL, leaving out empty ones. */
export function toSearchParams(f: CaseFilters): URLSearchParams {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(f)) {
    if (Array.isArray(value)) value.forEach((v) => params.append(key, v));
    else if (value !== undefined && value !== '') params.set(key, String(value));
  }
  return params;
}

/** Local midnight at the start of a `YYYY-MM-DD` day, as the UTC `LocalDateTime` string the API expects. */
export function localDayStartUtc(value: string, addDays = 0) {
  const [y, m, d] = value.split('-').map(Number);
  return new Date(y, m - 1, d + addDays).toISOString().slice(0, 19);
}

type QueryValue = string | number | boolean | string[];

/**
 * The API query for the filters. A day range covers whole local days: From is the start of its day, To the start
 * of the day after (the API's To is exclusive). Last-seen dates are calendar dates and pass through unchanged.
 */
export function toCaseQuery(f: CaseFilters): Record<string, QueryValue> {
  const query: Record<string, QueryValue> = {};
  for (const [key, value] of Object.entries(f)) {
    if (value === undefined || value === '' || (Array.isArray(value) && value.length === 0))
      continue;
    if ((DAY_KEYS as string[]).includes(key)) {
      query[key] = localDayStartUtc(value as string, key.endsWith('To') ? 1 : 0);
    } else {
      query[key] = value as QueryValue;
    }
  }
  return query;
}

/** The admin case table, one cursor page at a time. */
export function useAdminCases(filters: CaseFilters, size = 25) {
  return useInfiniteQuery({
    queryKey: ['admin-cases', filters, size],
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) =>
      unwrap<Schemas['AdminCaseCursorResponse']>(
        await api.GET('/api/v1/admin/cases', {
          params: { query: { ...toCaseQuery(filters), cursor: pageParam, size } as never },
        }),
      ),
    getNextPageParam: (last) => (last.hasNext ? (last.nextCursor ?? undefined) : undefined),
  });
}

/** The date column that matches the active sort, for the table's date column. */
export function sortDate(row: AdminCaseRow, sort: Sort = 'SUBMITTED'): string | null | undefined {
  switch (sort) {
    case 'SUBMITTED':
      return row.submittedAt;
    case 'PUBLISHED':
      return row.approvedAt;
    case 'RESOLVED':
      return row.resolvedAt;
    case 'CLOSED':
      return row.closedAt;
    case 'UPDATED':
      return row.updatedAt;
    case 'LAST_SEEN':
      return row.lastSeenDate;
  }
}
