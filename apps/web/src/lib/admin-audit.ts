import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { localDayStartUtc } from '@/lib/admin-cases';
import { api, unwrap, type Schemas } from '@/lib/api/client';

export type AuditRow = Schemas['AdminAuditEventResponse'];

export const ACTOR_ROLES = ['REGISTERED_USER', 'MODERATOR', 'SUPER_ADMIN', 'SYSTEM'] as const;
export const TARGET_TYPES = [
  'CASE',
  'CASE_FILE',
  'USER',
  'COMMENT',
  'CONTENT_REPORT',
  'VERIFICATION_REQUEST',
  'AUDIT_EVENT',
] as const;
/** `actor` value meaning "events with no user actor". */
export const SYSTEM = 'SYSTEM';

/** Filters as they live in the page URL. `from`/`to` are plain `YYYY-MM-DD` days, both shown inclusive. */
export type AuditFilters = {
  action: string[];
  actorRole: string[];
  actor?: string;
  targetType?: string;
  targetId?: number;
  caseId?: number;
  id?: number;
  from?: string;
  to?: string;
};

const ACTION = /^[A-Z][A-Z0-9_]*(\.[A-Z][A-Z0-9_]*)*$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

function positive(value: string | null) {
  return value !== null && /^[1-9]\d{0,17}$/.test(value) ? Number(value) : undefined;
}

/** Reads filters from the URL, dropping anything unknown or malformed. */
export function parseAuditFilters(params: URLSearchParams): AuditFilters {
  const f: AuditFilters = {
    action: params.getAll('action').filter((a) => ACTION.test(a)),
    actorRole: params
      .getAll('actorRole')
      .filter((r) => (ACTOR_ROLES as readonly string[]).includes(r)),
  };
  const actor = params.get('actor')?.trim();
  if (actor) f.actor = actor;
  const targetType = params.get('targetType');
  if (targetType && (TARGET_TYPES as readonly string[]).includes(targetType))
    f.targetType = targetType;
  for (const key of ['targetId', 'caseId', 'id'] as const) {
    const n = positive(params.get(key));
    if (n !== undefined) f[key] = n;
  }
  for (const key of ['from', 'to'] as const) {
    const d = params.get(key);
    if (d && DATE.test(d)) f[key] = d;
  }
  return f;
}

/** Writes filters to the URL, leaving out empty ones. */
export function toAuditSearchParams(f: AuditFilters): URLSearchParams {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(f)) {
    if (Array.isArray(value)) value.forEach((v) => params.append(key, v));
    else if (value !== undefined && value !== '') params.set(key, String(value));
  }
  return params;
}

/** The API query: `from` is the start of its local day, `to` the start of the day after (exclusive). */
export function toAuditQuery(f: AuditFilters): Record<string, string | number | string[]> {
  const query: Record<string, string | number | string[]> = {};
  for (const [key, value] of Object.entries(f)) {
    if (value === undefined || value === '' || (Array.isArray(value) && value.length === 0))
      continue;
    if (key === 'from') query.from = localDayStartUtc(value as string);
    else if (key === 'to') query.to = localDayStartUtc(value as string, 1);
    else query[key] = value as string | number | string[];
  }
  return query;
}

/** Where a row's target opens in the admin screens; undefined when there is no page for it. */
export function targetHref(row: AuditRow, userEmail?: string): string | undefined {
  switch (row.targetType) {
    case 'CASE':
      return `/admin/cases/${row.targetId}`;
    case 'AUDIT_EVENT':
      return `/admin/audit?id=${row.targetId}`;
    case 'USER':
      return userEmail ? `/admin/users?q=${encodeURIComponent(userEmail)}` : undefined;
    default:
      return undefined;
  }
}

/** The audit log, newest first, one cursor page at a time. */
export function useAuditEvents(filters: AuditFilters, size = 50) {
  return useInfiniteQuery({
    queryKey: ['admin-audit', filters, size],
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) =>
      unwrap<Schemas['AdminAuditEventCursorResponse']>(
        await api.GET('/api/v1/admin/audit-events', {
          params: { query: { ...toAuditQuery(filters), cursor: pageParam, size } as never },
        }),
      ),
    getNextPageParam: (last) => (last.hasNext ? (last.nextCursor ?? undefined) : undefined),
  });
}

/** Every action the log can record, for the action filter. */
export function useAuditActions() {
  return useQuery({
    queryKey: ['admin-audit-actions'],
    queryFn: async () => unwrap<string[]>(await api.GET('/api/v1/admin/audit-events/actions')),
    staleTime: Infinity,
  });
}
