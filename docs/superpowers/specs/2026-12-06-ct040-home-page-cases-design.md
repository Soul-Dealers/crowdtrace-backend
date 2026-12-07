# CT-040 — Home page cases and case page layout

## Why

The home page (`/`) shows at most 3 "Top Trending Cases". These are picked in the browser from the 50 most recently
approved missing cases, keeping only children or people last seen within 10 days. Older cases can never appear,
adults who have been missing a while never show, and "trending" uses no activity at all. Edem wants a bigger and more
relevant home page that is fair to every missing person, and lets the team pin cases the way shops show featured
products. Edem also wants the cards to show the person's photo, and the case page to give the photo and the discussion
more room.

## Goals

- The home page draws from **every** approved case, not a 50-row sample.
- Every missing person gets a turn on the front page, however long they have been missing.
- Super Admins can feature cases for a limited time.
- Cards lead with the person's photo.
- The side panel shows exact counts.
- On the case page, the discussion is visible straight away.

## Non-goals

- Ranking by follows, comments or views. This would reward cases that already get attention. Edem accepted this
  call.
- Personalisation or region-based home pages.
- Sightings data. The sightings panel stays as it is.
- Reordering featured slots by hand.

## Anti-goals

- A popularity loop that buries quiet cases.
- Ticking countdown timers. They read as "something happens when this runs out".
- Showing deceased cases on the home page.

## Approaches considered

Codex (`gpt-6-astra`), Antigravity and Claude each proposed designs. All three agreed on the points under Goals,
Non-goals and Anti-goals.

- **A. Sections (chosen):** Featured, Recently missing, a daily rotation of older missing cases, and Recently found
  safe. Each section has one job and a clear rule. The rotation section is what keeps older cases visible.
- **B. One ranked feed:** a single scoring formula mixes recency, featured status and rotation. It is more compact,
  but the weights quietly decide whose disappearance matters more.
- **C. Region first:** a "near you" section from a region the visitor picks. It is useless for visitors who haven't
  picked a region, and the busiest regions dominate.

Edem picked A, plus Antigravity's two additions: a found-safe section and exact counts.

## Design

### Home page (`apps/web/src/app/page.tsx`)

Sections, top to bottom. Each section shows its cards in a grid.

| Section | Count | Rule | "See more" link |
|---|---|---|---|
| Featured by the team | 0–4, hidden when empty | Active features, newest featured first | none (every featured case is already shown) |
| Recently missing | 6 | Approved + MISSING, not featured, `last_seen_date DESC, approved_at DESC, id DESC` | `/cases?status=MISSING` |
| Still missing — keep looking | 6 | Today's rotation (below), excluding cases already shown above | `/cases?status=MISSING` |
| Recently found safe | 4, compact cards | Approved + FOUND_SAFE, `resolved_at DESC, id DESC` | `/cases?status=FOUND_SAFE` |

No case appears twice on the page. There is no age rule anywhere: "Under 18" stays as a pill on the card.

The mission card in the side panel shows **exact** open (approved + MISSING) and found-safe counts, replacing "50+".

**Card (design B, picked in the mockup):** a large photo leads the card. A quiet "Missing N days" tag sits on the
photo, counted from `last_seen_date`. Below the photo come the name, then age · region · "last seen <date>", then the
"Under 18" pill when it applies. The flip-clock and the sightings bars come off this card. A case with no photo falls
back to the initials avatar at photo size. Found-safe cards are smaller, carry a "Found safe" tag instead of the days
count, and link to the case.

### Daily rotation ("Still missing")

Fairness rule: the cases that have waited longest since their last rotation slot go first.

- Add a `home_rotations(rotation_date, case_id)` table, unique per pair.
- The first home request of a UTC day picks today's set and stores it:
  - Candidates are approved + MISSING cases that are not featured and not in today's "Recently missing" six.
  - Each candidate is ordered by its most recent `rotation_date`, never-rotated cases first, then `approved_at ASC`,
    then `id ASC`.
  - The first 6 are stored.
- Later requests that day read the stored set. Members that are no longer eligible (found, taken down) are dropped,
  and the gaps are not refilled until tomorrow.
- Two simultaneous first requests must not create two sets. How that is enforced is the builder's call.

### Featured cases

- **Who:** Super Admins only. Moderators can't feature.
- **Limit:** at most 4 active at once. A fifth request is refused, and the refusal names the cases holding the slots.
- **Duration:** 7 days from featuring. Renewing restarts the 7 days. Nothing renews automatically.
- **Reason:** required, short, internal. Never shown publicly.
- **Eligible cases:** approved + MISSING only.
- **Ending:**
  - A feature ends when it expires, when a Super Admin unfeatures the case, or when the case leaves approved + MISSING
    (found, closed, taken down).
  - Reopening a case does not restore its feature.
  - Public reads always recheck eligibility and expiry. A stale row must never show a found or taken-down case.
- **Clearing (Claude's call):** casefile publishes no status-changed event. So `case_features` lives in the casefile
  module, and the lifecycle and takedown code deletes a case's feature in the same transaction as the status change.
  Without that, a reopened case would get its feature back.
- **Renew and the limit (Claude's call):**
  - Renewing moves only the expiry. A renewed case keeps its place in the section.
  - Renewing is allowed even when all four slots are full.
  - Expired or no-longer-eligible features never count toward the limit.
- **Storage:** a `case_features` table holding the current feature for each case: case, featured by, reason, featured
  at and expires at. This is working state, not the audit record.
- **Audit:** featuring, renewing and unfeaturing each append an event through the existing `AuditRecorder`, with the
  actor and case. *As built:* CT-020 D6 allows no free text or timestamps in audit metadata, so each event carries
  `featureId`, and the reason and expiry stay on that `case_features` row. To keep them, rows are never deleted: one
  row per grant, ended by `ended_at`, and a renewal adds a new row that keeps the original `featured_at`. Audit rows stay append-only, per the global rule. An expiry or a status change needs
  no audit event of its own, because the status change is already audited.
- **Where admins do it:** the admin case page (`/admin/cases/[id]`) gets these controls:
  - A "Feature on home page" action that asks for a reason.
  - While the case is featured, its expiry, plus "Renew" and "Unfeature".

### API

- `GET /api/public/home`: public, no auth. Returns `{ featured, recentlyMissing, stillMissing, recentlyFoundSafe,
  openCount, foundSafeCount }`.
  - The four lists contain `PublicCaseSummaryResponse` items, with the thumbnail photo id.
  - The response uses the usual `ApiResponse` envelope.
- `PUT /api/v1/admin/cases/{caseId}/feature` with body `{ reason }`: features a case, or renews it if it is already
  featured. Super Admin only.
- `DELETE /api/v1/admin/cases/{caseId}/feature`: unfeatures a case. Super Admin only.
- The admin case detail response gains the case's current feature, or null.
- Afterwards, update the OpenAPI snapshot and the web types, as the project CLAUDE.md describes.

### Case page (`apps/web/src/app/cases/[id]/page.tsx`)

Confirmed in the mockup.

- The photo column is wider, and the name, details, pills and contact card move right to make room.
- The Profile/Discussion tabs go. The discussion ("Tips and updates") sits directly under the header. The
  `?tab=discussion` links still land on the discussion and must not break.
- The side panel shows Sightings, then a **Profile** panel (last seen, last seen at, physical description, clothing,
  circumstances, published, resolved), then a "Community rules →" link instead of the full rules.
- The link goes to wherever the rules already live in the app. If no page has them, the builder adds a small
  `/community-rules` page with the existing `CommunityRules` content.

### Housekeeping

- Add `.superpowers/` to `.gitignore`.
- Record CT-040 in `docs/TASKS_INDEX.md` and `docs/changelog.md`.

## Constraints

- Spring Modulith boundaries. Discovery reads through casefile's public interfaces.
- Real PostgreSQL in tests.
- The home endpoint's queries must use indexes, not seq scans, as in CT-036's plan tests.
- All dates are in UTC.
- E2E covers the home page sections and the featuring flow.

## Left to the builder

- The exact photo-column width on the case page.
- The mobile layout of the new sections. Follow the existing snap-scroll pattern.
- How to make the daily rotation safe when two first requests arrive together.
- Index choices.
