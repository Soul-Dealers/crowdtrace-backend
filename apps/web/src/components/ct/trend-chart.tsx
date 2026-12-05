import { cn } from '@/lib/utils';

export type TrendSeries = { key: string; label: string };

const STROKES = ['stroke-info', 'stroke-brand', 'stroke-warning'];
const SWATCHES = ['bg-info', 'bg-brand', 'bg-warning'];
const WIDTH = 600;
const HEIGHT = 120;
const PAD = 4;

/** One line per series over the buckets, oldest first. Plain SVG; the label carries the totals for screen readers. */
export function TrendChart({
  points,
  series,
  className,
}: {
  points: ({ start: string } & Record<string, unknown>)[];
  series: TrendSeries[];
  className?: string;
}) {
  const value = (point: Record<string, unknown>, key: string) => Number(point[key] ?? 0);
  const totals = series.map((s) => points.reduce((sum, p) => sum + value(p, s.key), 0));
  const max = Math.max(1, ...series.flatMap((s) => points.map((p) => value(p, s.key))));
  const x = (i: number) =>
    points.length <= 1 ? WIDTH / 2 : PAD + (i * (WIDTH - 2 * PAD)) / (points.length - 1);
  const y = (v: number) => HEIGHT - PAD - (v / max) * (HEIGHT - 2 * PAD);
  const label = series.map((s, i) => `${s.label} ${totals[i]}`).join(', ');

  return (
    <figure className={cn('space-y-2', className)}>
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        preserveAspectRatio="none"
        className="h-28 w-full"
        role="img"
        aria-label={`Trend over ${points.length} periods: ${label}`}
      >
        <line
          x1={0}
          x2={WIDTH}
          y1={HEIGHT - PAD}
          y2={HEIGHT - PAD}
          className="stroke-border"
          strokeWidth={1}
        />
        {series.map((s, i) => (
          <polyline
            key={s.key}
            fill="none"
            strokeWidth={2}
            vectorEffect="non-scaling-stroke"
            strokeLinejoin="round"
            className={STROKES[i % STROKES.length]}
            points={points.map((p, j) => `${x(j)},${y(value(p, s.key))}`).join(' ')}
          />
        ))}
      </svg>
      <figcaption className="flex flex-wrap gap-4 text-xs text-text-subtle">
        {series.map((s, i) => (
          <span key={s.key} className="inline-flex items-center gap-1.5">
            <span className={cn('h-2 w-2 rounded-full', SWATCHES[i % SWATCHES.length])} />
            {s.label} ({totals[i]})
          </span>
        ))}
      </figcaption>
    </figure>
  );
}
