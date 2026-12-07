'use client';

import Link from 'next/link';
import { useState } from 'react';
import { WithRail } from '@/components/ct/app-shell';
import { CommunityRules } from '@/components/ct/community-rules';
import { FoundSafeCard, HomeCaseCard, type HomeCase } from '@/components/ct/home-case-card';
import { MissionCard } from '@/components/ct/mission-card';
import { Panel } from '@/components/ct/panel';
import { errorMessage } from '@/lib/api/client';
import { toHomeCase, useHome } from '@/lib/home';
import { cn } from '@/lib/utils';

function SectionHeader({ id, title, note, more }: { id: string; title: string; note?: string; more?: string }) {
  return (
    <div className="flex flex-wrap items-center gap-x-2 gap-y-1 border-y border-border bg-band px-5 py-3 text-sm text-muted-foreground">
      <span className="size-2 rounded-full bg-warning" aria-hidden />
      <h2 id={id} className="font-mono text-foreground">{title}</h2>
      {note && <span className="hidden sm:inline">· {note}</span>}
      {more && <Link href={more} className="ml-auto text-info hover:underline">See more</Link>}
    </div>
  );
}

/**
 * Snap-scrolls sideways on phones, a grid from md up. On md+ only the first row shows until expanded, so every
 * section stays within reach without scrolling past long lists.
 */
function CardRow({ items, columns, compact, row, expanded }: {
  items: HomeCase[];
  columns: string;
  compact?: boolean;
  row: number;
  expanded: boolean;
}) {
  return (
    <ul className={cn('flex snap-x snap-mandatory overflow-x-auto md:grid md:overflow-visible', columns)}>
      {items.map((item, i) => (
        <li key={item.id} className={cn('shrink-0 snap-start md:w-auto', compact ? 'w-[60%]' : 'w-[70%]',
          !expanded && i >= row && 'md:hidden')}>
          {compact ? <FoundSafeCard item={item} /> : <HomeCaseCard item={item} />}
        </li>
      ))}
    </ul>
  );
}

function Section({ id, title, note, more, items, compact }: {
  id: string;
  title: string;
  note?: string;
  more?: string;
  items: HomeCase[];
  compact?: boolean;
}) {
  const [expanded, setExpanded] = useState(false);
  const row = compact ? 4 : 3;
  const hidden = items.length - row;
  return (
    <section aria-labelledby={`${id}-title`} data-testid={id}>
      <SectionHeader id={`${id}-title`} title={title} note={note} more={more} />
      <CardRow items={items} compact={compact} row={row} expanded={expanded}
        columns={compact ? 'md:grid-cols-4' : 'md:grid-cols-3'} />
      {hidden > 0 && (
        <button type="button" onClick={() => setExpanded((e) => !e)} aria-expanded={expanded}
          className="hidden w-full border-t border-border px-5 py-2 text-sm text-info hover:bg-band md:block">
          {expanded ? 'Show less' : `Show ${hidden} more`}
        </button>
      )}
    </section>
  );
}

export default function HomePage() {
  const home = useHome();
  const data = home.data;
  const list = (items?: Parameters<typeof toHomeCase>[0][]) => (items ?? []).map(toHomeCase);
  const featured = list(data?.featured);
  const recent = list(data?.recentlyMissing);
  const still = list(data?.stillMissing);
  const safe = list(data?.recentlyFoundSafe);

  return (
    <WithRail rail={<>
      <MissionCard stats={{ openCases: data?.openCount, foundSafe: data?.foundSafeCount }} />
      <CommunityRules />
    </>}>
      <Panel className="rounded-3xl">
        <div className="space-y-2 p-5">
          <h1 className="text-3xl font-semibold">Search status</h1>
          <p className="text-muted-foreground">
            Everyone still missing gets a turn here, however long they have been gone.
          </p>
        </div>

        {home.isError && <p className="p-5 text-sm text-destructive">{errorMessage(home.error)}</p>}
        {home.isPending && (
          <div className="grid gap-px md:grid-cols-3" aria-busy>
            {[0, 1, 2].map((i) => <div key={i} className="m-4 h-72 animate-pulse rounded-xl bg-muted" />)}
          </div>
        )}
        {home.isSuccess && (
          <>
            {featured.length > 0 && <Section id="home-featured" title="Featured by the team" items={featured} />}
            <Section id="home-recent" title="Recently missing" note="newest last-seen first"
              more="/cases?status=MISSING" items={recent} />
            {recent.length === 0 && featured.length === 0 && (
              <p className="p-5 text-sm text-muted-foreground">No one is listed as missing right now.</p>
            )}
            {still.length > 0 && (
              <Section id="home-still" title="Still missing — keep looking" note="a different group every day"
                more="/cases?status=MISSING" items={still} />
            )}
            {safe.length > 0 && (
              <Section id="home-safe" title="Recently found safe" more="/cases?status=FOUND_SAFE" items={safe} compact />
            )}
          </>
        )}
      </Panel>
    </WithRail>
  );
}
