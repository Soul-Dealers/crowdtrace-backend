/** Display helpers shared by case components. Dates from the API are ISO strings (UTC calendar dates). */

export function daysSince(isoDate: string, now: Date = new Date()): number {
  const then = Date.parse(isoDate.length === 10 ? `${isoDate}T00:00:00Z` : isoDate);
  return Math.max(0, Math.floor((now.getTime() - then) / 86_400_000));
}

export function caseKindLabel(age: number): string {
  return age < 18 ? 'Missing child' : 'Missing person';
}

export function formatShortDate(isoDate: string): string {
  return new Date(isoDate.length === 10 ? `${isoDate}T00:00:00Z` : isoDate)
    .toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
}

export function humanRegion(region: string): string {
  return region.toLowerCase().split('_').map((w) => w[0].toUpperCase() + w.slice(1)).join(' ');
}

/** 0–999, then 1K, 1.2K, 12.3K, 123K, then 1M; rounds down, so 999,999 never reads as 1000K. */
export function formatCount(count: number): string {
  for (const [size, suffix] of [[1_000_000, 'M'], [1_000, 'K']] as const) {
    if (count >= size) {
      const tenths = Math.floor(count / (size / 10));
      return `${tenths >= 1_000 ? Math.floor(tenths / 10) : tenths / 10}${suffix}`;
    }
  }
  return String(count);
}

/** Ghana numbers read best in 3-3-4 groups: 024 561 7720. */
export function formatPhone(phone: string): string {
  const digits = phone.replace(/\D/g, '');
  const local = digits.startsWith('233') ? `0${digits.slice(3)}` : digits;
  return local.length === 10 ? `${local.slice(0, 3)} ${local.slice(3, 6)} ${local.slice(6)}` : phone;
}

/** What a Ghana phone field keeps of its input: digits only, +233 as a leading 0, never more than 10. */
export function phoneDigits(input: string): string {
  return input.replace(/\D/g, '').replace(/^233/, '0').slice(0, 10);
}

/** "just now", "5 min ago", "3 h ago", "2 d ago", then a short date. API timestamps are UTC without a zone. */
export function timeAgo(isoDateTime: string, now: Date = new Date()): string {
  const zoned = /[zZ]|[+-]\d\d:?\d\d$/.test(isoDateTime) ? isoDateTime : `${isoDateTime}Z`;
  const minutes = Math.floor((now.getTime() - Date.parse(zoned)) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 24 * 60) return `${Math.floor(minutes / 60)} h ago`;
  if (minutes < 30 * 24 * 60) return `${Math.floor(minutes / (24 * 60))} d ago`;
  return formatShortDate(zoned);
}
