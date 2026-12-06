import { describe, expect, it } from 'vitest';
import {
  formatDayMonth,
  initialPublicArea,
  ownStateLabel,
  publicSightingLabel,
  sendErrorText,
  todayInAccra,
} from './sightings';

describe('public sighting list', () => {
  it('shows the area and the day seen', () => {
    expect(publicSightingLabel({ seenOn: '2026-12-03', publicArea: 'Adum, Kumasi' })).toBe('Adum, Kumasi · 3 Dec');
  });

  it('shows the date only when the family hides areas', () => {
    expect(publicSightingLabel({ seenOn: '2026-12-03', publicArea: null })).toBe('3 Dec');
  });

  it('reads calendar dates as UTC, whatever the viewer’s zone', () => {
    expect(formatDayMonth('2026-01-01')).toBe('1 Jan');
    expect(formatDayMonth('2026-12-31')).toBe('31 Dec');
  });
});

describe('sending', () => {
  it('uses Accra’s date, which is UTC', () => {
    expect(todayInAccra(new Date('2026-12-06T23:59:00Z'))).toBe('2026-12-06');
    expect(todayInAccra(new Date('2026-12-07T00:00:00Z'))).toBe('2026-12-07');
  });

  it('tells the sender only whether a sighting was checked', () => {
    expect(ownStateLabel('RECEIVED')).toBe('Received');
    expect(ownStateLabel('CHECKED')).toBe('Checked');
  });

  it('explains the rate limit', () => {
    expect(sendErrorText(429, 'Too Many Requests')).toBe('You’ve sent several sightings recently. Try again in an hour.');
    expect(sendErrorText(409, 'This case is no longer missing')).toBe('This case is no longer missing');
  });
});

describe('checking', () => {
  it('starts the public area as the sender’s area, cut to 60 characters', () => {
    expect(initialPublicArea({ area: 'Adum, Kumasi', publicArea: null })).toBe('Adum, Kumasi');
    expect(initialPublicArea({ area: 'x'.repeat(80), publicArea: null })).toHaveLength(60);
    expect(initialPublicArea({ area: 'Exact address 4', publicArea: 'Adum' })).toBe('Adum');
  });
});
