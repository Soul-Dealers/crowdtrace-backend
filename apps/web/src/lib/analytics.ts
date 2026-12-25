/** Drops the query string and hash: ours carry emails and names, which must not reach analytics. */
export function stripUrlParams<T extends { url: string }>(event: T): T {
  return { ...event, url: event.url.split(/[?#]/)[0] };
}
