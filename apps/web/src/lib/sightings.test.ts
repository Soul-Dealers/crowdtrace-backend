import { QueryClient } from '@tanstack/react-query';
import { describe, expect, it } from 'vitest';
import {
  formatDayMonth,
  invalidateAfterMark,
  initialPublicArea,
  ownResult,
  helpedText,
  senderRecordText,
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

  it('tells the sender the result in soft words, with the reason when one was given', () => {
    expect(ownResult({ state: 'RECEIVED' }).text).toBe('Received');
    expect(ownResult({ state: 'HELPED' })).toEqual({ text: 'This helped. Thank you.', good: true });
    expect(ownResult({ state: 'NOT_A_MATCH', reason: null }).text).toBe('Not a match');
    expect(ownResult({ state: 'NOT_A_MATCH', reason: 'SOMEONE_ELSE' }).text).toBe('Probably someone else');
  });

  it('says only "Checked" when the family hides sighting areas', () => {
    expect(ownResult({ state: 'CHECKED' })).toEqual({ text: 'Checked', good: false });
  });

  it('counts what helped', () => {
    expect(helpedText(1)).toBe('1 of your sightings helped.');
    expect(helpedText(3)).toBe('3 of your sightings helped.');
    expect(senderRecordText({ memberSince: '2026-12-01', helped: 1 })).toBe('Member since Dec 2026 · 1 sighting helped');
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

describe('marking', () => {
  it('refreshes the list, the public panel and the queue, but never a photo link', async () => {
    const qc = new QueryClient();
    const keys = {
      list: ['sightings', 7, 'admin'],
      public: ['sightings', 7, 'public'],
      queue: ['sightings', 'queue', 20],
      photo: ['sightings', 7, 'admin', 'photo', 3, 9],
      settings: ['sightings', 7, 'admin', 'settings'],
      otherCase: ['sightings', 8, 'admin'],
    };
    for (const key of Object.values(keys)) qc.setQueryData(key, 'x');

    await invalidateAfterMark(qc, 7, 'admin');

    const stale = (key: unknown[]) => qc.getQueryState(key)?.isInvalidated;
    expect(stale(keys.list)).toBe(true);
    expect(stale(keys.public)).toBe(true);
    expect(stale(keys.queue)).toBe(true);
    expect(stale(keys.photo)).toBe(false);
    expect(stale(keys.settings)).toBe(false);
    expect(stale(keys.otherCase)).toBe(false);
  });
});
