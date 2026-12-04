import { afterEach, describe, expect, it } from 'vitest';
import { parseCaseFilters, toCaseQuery, toSearchParams, type CaseFilters } from './admin-cases';

const originalTz = process.env.TZ;
afterEach(() => {
  process.env.TZ = originalTz;
});

describe('case filters in the URL', () => {
  it('round-trips every filter', () => {
    const filters: CaseFilters = {
      sort: 'CLOSED',
      direction: 'ASC',
      reviewStatus: ['APPROVED', 'TAKEN_DOWN'],
      caseStatus: ['CLOSED'],
      region: ['ASHANTI'],
      gender: ['FEMALE'],
      priorityMinor: true,
      duplicateFlag: false,
      ageMin: 3,
      ageMax: 17,
      submittedFrom: '2026-01-01',
      closedTo: '2026-06-30',
      lastSeenFrom: '2026-05-01',
      q: 'Hiram',
      reporterEmail: 'a@example.com',
    };
    expect(parseCaseFilters(toSearchParams(filters))).toEqual(filters);
  });

  it('keeps repeated multi-select values', () => {
    const params = new URLSearchParams(
      'reviewStatus=SUBMITTED&reviewStatus=UNDER_REVIEW&region=VOLTA',
    );
    expect(parseCaseFilters(params)).toMatchObject({
      reviewStatus: ['SUBMITTED', 'UNDER_REVIEW'],
      region: ['VOLTA'],
    });
  });

  it('ignores unknown and malformed values', () => {
    const f = parseCaseFilters(
      new URLSearchParams('sort=NAME&reviewStatus=NOPE&ageMin=x&submittedFrom=yesterday'),
    );
    expect(f).toEqual({ reviewStatus: [], caseStatus: [], region: [], gender: [] });
  });
});

describe('case filters sent to the API', () => {
  it.each([
    ['Pacific/Kiritimati', '2026-05-31T10:00:00', '2026-06-01T10:00:00'],
    ['America/Adak', '2026-06-01T09:00:00', '2026-06-02T09:00:00'],
  ])('turns a day range into UTC bounds in %s, To covering the whole day', (tz, from, to) => {
    process.env.TZ = tz;
    const query = toCaseQuery({
      ...empty(),
      submittedFrom: '2026-06-01',
      submittedTo: '2026-06-01',
    });
    expect(query.submittedFrom).toBe(from);
    expect(query.submittedTo).toBe(to);
  });

  it.each(['Pacific/Kiritimati', 'America/Adak'])('sends last-seen dates unchanged in %s', (tz) => {
    process.env.TZ = tz;
    const query = toCaseQuery({ ...empty(), lastSeenFrom: '2026-06-01', lastSeenTo: '2026-06-30' });
    expect(query.lastSeenFrom).toBe('2026-06-01');
    expect(query.lastSeenTo).toBe('2026-06-30');
  });

  it('omits empty filters and keeps multi-selects as arrays', () => {
    expect(toCaseQuery({ ...empty(), caseStatus: ['CLOSED', 'FOUND_SAFE'] })).toEqual({
      caseStatus: ['CLOSED', 'FOUND_SAFE'],
    });
  });
});

function empty(): CaseFilters {
  return { reviewStatus: [], caseStatus: [], region: [], gender: [] };
}
