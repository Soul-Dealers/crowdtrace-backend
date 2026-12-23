import fc from 'fast-check';
import { describe, expect, it } from 'vitest';
import { daysSince, formatCount, formatPhone, humanRegion, phoneDigits, timeAgo } from './case-display';

const digits = (n: number) => fc.array(fc.integer({ min: 0, max: 9 }), { minLength: n, maxLength: n }).map((d) => d.join(''));

describe('case display helpers', () => {
  it('formatPhone shows any Ghana number, local or +233, as 0XX XXX XXXX', () => {
    fc.assert(fc.property(digits(9), fc.constantFrom('0', '+233', '233', '+233 '), (rest, prefix) => {
      expect(formatPhone(prefix + rest)).toBe(`0${rest.slice(0, 2)} ${rest.slice(2, 5)} ${rest.slice(5)}`);
    }));
  });

  it('formatPhone is idempotent and never loses digits it does not reformat', () => {
    fc.assert(fc.property(fc.string(), (phone) => {
      const once = formatPhone(phone);
      expect(formatPhone(once)).toBe(once);
      if (once !== phone) expect(once.replace(/\D/g, '').slice(1)).toBe(phone.replace(/\D/g, '').replace(/^(233|0)/, ''));
    }));
  });

  it('phoneDigits keeps a Ghana number, local or +233 with any spacing, and drops extra digits', () => {
    fc.assert(fc.property(digits(9), digits(3), fc.constantFrom('0', '+233', '233', '+233 '), (rest, extra, prefix) => {
      expect(phoneDigits(`${prefix}${rest.slice(0, 2)} ${rest.slice(2)}${extra}`)).toBe(`0${rest}`);
    }));
  });

  it('formatCount shortens views the way Twitter does', () => {
    const shown: [number, string][] = [[0, '0'], [999, '999'], [1_000, '1K'], [1_250, '1.2K'], [12_345, '12.3K'],
      [100_900, '100K'], [999_999, '999K'], [1_000_000, '1M'], [1_290_000, '1.2M']];
    for (const [count, text] of shown) expect(formatCount(count)).toBe(text);
  });

  it('formatCount never overstates a count and stays short', () => {
    fc.assert(fc.property(fc.nat(999_999_999), (count) => {
      const text = formatCount(count);
      const unit = text.endsWith('M') ? 1_000_000 : text.endsWith('K') ? 1_000 : 1;
      expect(Math.round(parseFloat(text) * unit)).toBeLessThanOrEqual(count);
      expect(text.length).toBeLessThanOrEqual(5);
    }));
  });

  it('humanRegion round-trips every enum-shaped region', () => {
    const word = fc.stringMatching(/^[A-Z]{1,10}$/);
    fc.assert(fc.property(fc.array(word, { minLength: 1, maxLength: 4 }), (words) => {
      const region = words.join('_');
      expect(humanRegion(region).toUpperCase().replaceAll(' ', '_')).toBe(region);
    }));
  });

  const instant = fc.date({ min: new Date('2000-01-01'), max: new Date('2040-01-01'), noInvalidDate: true });

  it('daysSince is never negative and never decreases as time passes', () => {
    fc.assert(fc.property(instant, instant, fc.nat(10_000), (then, now, later) => {
      const iso = then.toISOString().slice(0, 10);
      const today = daysSince(iso, now);
      expect(today).toBeGreaterThanOrEqual(0);
      expect(daysSince(iso, new Date(now.getTime() + later * 3_600_000))).toBeGreaterThanOrEqual(today);
    }));
  });

  it('timeAgo reads a zoneless API timestamp as UTC', () => {
    fc.assert(fc.property(instant, instant, (then, now) => {
      const utc = then.toISOString();
      expect(timeAgo(utc.slice(0, -1), now)).toBe(timeAgo(utc, now));
    }));
  });
});
