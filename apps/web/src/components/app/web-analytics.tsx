'use client';

import { Analytics } from '@vercel/analytics/next';
import { stripUrlParams } from '@/lib/analytics';

/** Vercel page views. A client component because `beforeSend` is a function. */
export function WebAnalytics() {
  return <Analytics beforeSend={stripUrlParams} />;
}
