import { usePathname, useRouter, useSearchParams } from 'next/navigation';
import { useEffect, useRef, useState } from 'react';

/**
 * Filters held in state and mirrored to the URL. State is the source of truth while the user edits, because the
 * router updates the URL after a delay and rebuilding from it would drop fast changes. A URL change the page did
 * not make itself (a link to the same page with other parameters) replaces the filters.
 */
export function useUrlFilters<F>(
  parse: (params: URLSearchParams) => F,
  serialize: (filters: F) => URLSearchParams,
) {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const [filters, setFilters] = useState(() => parse(params));
  // URLs this page wrote that the router has not reported back yet.
  const pending = useRef(new Set<string>());
  const current = params.toString();

  useEffect(() => {
    if (pending.current.has(current)) {
      pending.current.delete(current);
      return;
    }
    pending.current.clear();
    setFilters(parse(new URLSearchParams(current)));
  }, [current, parse]);

  const update = (next: F) => {
    const search = serialize(next).toString();
    pending.current.add(search);
    setFilters(next);
    router.replace(`${pathname}${search ? `?${search}` : ''}`, { scroll: false });
  };
  return [filters, update] as const;
}
