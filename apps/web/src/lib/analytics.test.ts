import { expect, test } from 'vitest';
import { stripUrlParams } from './analytics';

test.each([
  ['https://x.test/verify-otp?email=a%40b.com', 'https://x.test/verify-otp'],
  ['https://x.test/cases?name=Ama&status=LIVE#top', 'https://x.test/cases'],
  ['https://x.test/cases/7#c-1?x', 'https://x.test/cases/7'],
  ['https://x.test/', 'https://x.test/'],
])('strips params from %s', (url, expected) => {
  expect(stripUrlParams({ type: 'pageview', url })).toEqual({ type: 'pageview', url: expected });
});
