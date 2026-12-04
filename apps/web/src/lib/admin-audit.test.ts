import { afterEach, describe, expect, it } from 'vitest';
import {
  parseAuditFilters,
  targetHref,
  toAuditQuery,
  toAuditSearchParams,
  type AuditFilters,
  type AuditRow,
} from './admin-audit';

const originalTz = process.env.TZ;
afterEach(() => {
  process.env.TZ = originalTz;
});

describe('audit filters in the URL', () => {
  it('round-trips every filter, SYSTEM included', () => {
    const filters: AuditFilters = {
      action: ['CASE.APPROVED', 'CASE.TAKEN_DOWN'],
      actorRole: ['SYSTEM'],
      actor: 'SYSTEM',
      targetType: 'CASE',
      targetId: 42,
      caseId: 7,
      id: 99,
      from: '2026-11-01',
      to: '2026-11-30',
    };
    expect(parseAuditFilters(toAuditSearchParams(filters))).toEqual(filters);
  });

  it('drops malformed values', () => {
    expect(
      parseAuditFilters(
        new URLSearchParams('actorRole=ROOT&targetId=x&from=today&action=lower.case'),
      ),
    ).toEqual({
      action: [],
      actorRole: [],
    });
  });
});

describe('audit filters sent to the API', () => {
  it('sends a day range as UTC bounds covering whole local days', () => {
    process.env.TZ = 'Pacific/Kiritimati';
    expect(
      toAuditQuery({ action: [], actorRole: [], from: '2026-06-01', to: '2026-06-01' }),
    ).toEqual({
      from: '2026-05-31T10:00:00',
      to: '2026-06-01T10:00:00',
    });
  });
});

describe('target links', () => {
  const row = (over: Partial<AuditRow>): AuditRow => ({
    id: 1,
    occurredAt: '2026-11-01T12:00:00',
    actorId: null,
    actorEmail: null,
    actorRole: 'SUPER_ADMIN',
    action: 'CASE.APPROVED',
    targetType: 'CASE',
    targetId: 5,
    targetEmail: null,
    metadata: {},
    correlationId: null,
    correctedBy: null,
    ...over,
  });

  it('links cases, audit events and users it can name', () => {
    expect(targetHref(row({}))).toBe('/admin/cases/5');
    expect(targetHref(row({ targetType: 'AUDIT_EVENT', targetId: 8 }))).toBe('/admin/audit?id=8');
    expect(targetHref(row({ targetType: 'USER', targetId: 3 }), 'a+b@example.com')).toBe(
      '/admin/users?q=a%2Bb%40example.com',
    );
  });

  it('leaves targets it cannot open as plain text', () => {
    expect(targetHref(row({ targetType: 'USER', targetId: 3 }))).toBeUndefined();
    expect(targetHref(row({ targetType: 'COMMENT' }))).toBeUndefined();
  });
});
