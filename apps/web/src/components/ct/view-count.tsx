import { ChartNoAxesColumn } from 'lucide-react';
import { formatCount } from '@/lib/case-display';
import { cn } from '@/lib/utils';

/** How often a case was opened: a small bar-chart icon and a short number. Nothing until the API sends a count. */
export function ViewCount({ count, className }: { count?: number; className?: string }) {
  if (count == null) return null;
  const exact = `${count.toLocaleString('en-GB')} ${count === 1 ? 'view' : 'views'}`;
  return (
    // relative keeps the sr-only text inside; otherwise it escapes the home card row and widens the page.
    <span title={exact} className={cn('relative inline-flex items-center gap-1 text-sm tabular-nums text-muted-foreground', className)}>
      <ChartNoAxesColumn className="size-4" aria-hidden />
      <span aria-hidden>{formatCount(count)}</span>
      <span className="sr-only">{exact}</span>
    </span>
  );
}
