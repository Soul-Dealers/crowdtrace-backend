import Link from 'next/link';
import { Megaphone } from 'lucide-react';

/** Numbers or short labels such as "50+"; unknown values render as a dash, never as zero. */
export type MissionStats = { openCases?: number | string; foundSafe?: number | string };

function Stat({ value, label }: { value?: number | string; label: string }) {
  return (
    <div className="text-center">
      <div className="text-2xl font-semibold">{value ?? '—'}</div>
      <div className="mt-1 text-sm text-[#ffd2b8]/80">{label}</div>
    </div>
  );
}

/** Right-rail headline stats and the main call to action. Unknown stats show a dash, not zero. */
export function MissionCard({ stats }: { stats: MissionStats }) {
  return (
    <section className="overflow-hidden rounded-2xl border border-border bg-panel">
      <div className="grid grid-cols-2 px-2 pt-5">
        <Stat value={stats.openCases} label="Open Cases" />
        <Stat value={stats.foundSafe} label="Found Safe" />
      </div>
      <div className="p-5 pt-6">
        <Link href="/report"
          className="flex items-center justify-center gap-2 rounded-xl bg-white px-4 py-3 text-base font-semibold text-black shadow-lg hover:bg-white/90">
          <Megaphone className="size-5 text-brand" /> Report A Missing Person
        </Link>
      </div>
    </section>
  );
}
