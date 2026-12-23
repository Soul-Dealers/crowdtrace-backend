# CT-041 Sightings — design

## Why

The case page has a "Sightings, last 14 days" panel that says "Not tracked yet". Today a sighting is a public comment
or a phone call to the family. We want sightings people can trust: nothing a stranger reports is shown publicly until
the family or a moderator has checked it.

## Goals

- A signed-in user reports a sighting on a public, missing case: the date they saw the person, the region, a short
  area ("Adum, Kumasi"), what they saw, and up to 3 photos.
- Sighting photos are private for good: only the family, moderators and super admins see them, even after the sighting
  is marked credible. They may show bystanders or where the person is staying.
- A sighting is private when it arrives. Only the case's reporter (the family), moderators and super admins can read
  it. The person who sent it sees the result in soft words, never the public area; see "Results for senders" below,
  which replaced the first version's "received or checked only".
- The family or a moderator marks each sighting **credible** or **not credible**. A new sighting is **unchecked**.
- When marking it credible, the checker sets the **public area** label. It starts as the sender's area and can be
  edited, so a stranger's exact address never reaches the page.
- The public case page shows credible sightings only:
  - the "Sightings, last 14 days" bars count credible sightings by the date seen;
  - a short list under the bars: "Adum, Kumasi · 3 Dec", newest first.
- The family (or a moderator) can hide the areas for a case, for example an adult who may have left on purpose. The
  bars still count; the list shows dates only.
- The family is told in the app when a new sighting arrives on their case.
- Moderators have a queue of unchecked sightings across all cases, oldest first, so a slow or unreachable family does
  not leave sightings unchecked.

## Results for senders (added 2026-12-23, Edem's call)

- Senders see **Received**, then **This helped. Thank you.** or **Not a match**. The checker may pick one fixed reason,
  shown instead of "Not a match": probably someone else, not enough detail to check, already reported.
- No free text: a stressed family could reveal something private, and naming the wrong detail teaches a hoaxer.
- While the family hides sighting areas, senders see only **Checked**, no reason; the case is left out of their
  "helped" count, and only the first check is announced. Someone looking for a person who fled can't learn which area
  was right.
- Your Sightings (`/sightings`, `GET /api/user/sightings`) lists them across public cases, with how many helped.
- No public score: it invites false sightings and punishes honest doubt. Moderators alone see an unnamed sender's
  record ("Member since Dec 2026 · 3 sightings helped").
- Known limit: purging a case's data deletes its sightings, so they leave these counts.

## Non-goals

- A map, GPS or exact coordinates.
- Photos in comments. Comments are public the moment they are posted; a photo there would skip the check.
- Sending sightings to the police. The family takes it from there, outside the app.
- Contacting the sender through the app.
- Sightings from signed-out visitors.
- Editing or withdrawing a sighting after sending it.

## Anti-goals (failure even if it works)

- Anything a sender wrote shown publicly before a check.
- The sender's identity, or the details text, ever shown publicly.
- An exact address on the public page.
- A sighting photo reachable by anyone but the family, moderators and super admins.

## Constraints

- casefile owns the case and its reporter (`CaseQueryService.findReporterId`, `isPublicCase`). Sightings live in
  **community**, beside comments and follows, and ask casefile through its public API.
- Audit metadata is ID, COUNT, FLAG and CODE only (CT-020), no free text. Marking a sighting is audited with the
  sighting id and the verdict code; the audit row is never edited.
- Rate limits are named policies in `rate-limit.policies`.
- The API snapshot (`docs/api/openapi.json`) and web types are regenerated; the change is additive.
- Migration V36: V34 is CT-036's and V35 is CT-040's. This branch is stacked on CT-040.

## Approaches

1. **Sightings as their own private record in community (picked).** A new table with a review state and its own
   endpoints. Privacy rules stay separate from the public discussion, and the public page reads only checked data.
2. **Sightings as a hidden kind of comment.** This reuses comment moderation, but comments are public by design, so
   every comment query would need a new privacy rule. One mistake leaks a sighting.
3. **Phone calls only; the family logs counts by hand.** No stranger data is stored, but there is no record of what
   was checked or by whom, and the family carries all the work.

Edem picked the public-visibility option "counts plus a rough area and date", with the family able to hide areas.

## Design

### Data

- `sightings`: id, case_id, submitted_by, seen_on (date), region (GhanaRegion), area (≤ 80), details (≤ 1000),
  verdict (UNCHECKED, CREDIBLE, NOT_CREDIBLE), public_area (≤ 60, set when credible), checked_by, checked_at,
  created_at.
- `case_sighting_settings`: case_id (PK), areas_hidden. No row means areas are shown.
- `sighting_photos`: sighting_id, file_id (a casefile file), position.

### Photos

Reuse the case file pipeline: upload, then attach.
- A new file purpose `SIGHTING_PHOTO`, private, under its own storage prefix. The sender uploads through the existing
  `POST /api/user/case-files` (same size, type checks, metadata stripping and upload rate limit as case photos).
- Sending the sighting names up to 3 uploaded file ids. community asks casefile, through a new public method, to
  attach them to the case. Only the uploader's own unattached `SIGHTING_PHOTO` files are accepted.
- Because the files are attached to the case and private, retention purges them like REPORT files.
- Viewing: community checks the caller may read the case's sightings, then asks casefile for a short-lived signed URL.
  The public photo endpoint never serves `SIGHTING_PHOTO` files.
- Photos stay viewable to the family and moderators after the case freezes, like the sighting text.
- Indexes for: credible sightings of a case by seen_on; unchecked sightings oldest first; a case's sightings; a
  sender's sightings.

### Rules

- Sending is allowed only while the case is public and missing.
- Once a case stops being missing (found safe, found deceased, closed) or is taken down, its sightings freeze: the
  public panel and list are not shown, they leave the moderator queue, and they can no longer be marked. The family
  and moderators can still read them. *(Builder's call, confirmed in review: showing where a found person was seen
  works against the reason areas can be hidden.)*
- seen_on is no earlier than the case's last-seen date and no later than today (Africa/Accra).
- Rate limit `user-sighting`: 10 an hour per user.
- Only the case's reporter, a moderator or a super admin can read or mark a case's sightings, or hide its areas.
  Anyone else gets 404, so a sighting's existence is not revealed.
- Both the family and moderators can mark a sighting, and either can mark it again; the latest verdict wins and each
  marking is audited. The family usually knows best and makes the first calls and enquiries; moderators can check by
  phone too and can overrule (Edem's call). A sighting cannot go back to unchecked.
- When a moderator changes a verdict the family set, the family is told in the app.
- Hiding or showing a case's areas is audited too (case id, the FLAG), since it is a privacy decision a moderator can
  make for the family. *(Builder's call.)*
- Retention (CT-032) does not delete cases; it purges a case's sensitive data and private files. When it purges a case,
  its sightings, their photos and its sighting settings are purged too.

### API (sketch; names are the builder's call)

- `POST /api/user/cases/{caseId}/sightings`: send a sighting.
- `GET /api/user/sightings?caseId=`: the caller's own sightings, each RECEIVED or CHECKED.
- `GET /api/user/cases/{caseId}/sightings`: the family's view of all sightings on their case, with photo ids.
- `GET /api/user/cases/{caseId}/sightings/{id}/photos/{fileId}`: redirect to a signed URL, for the family; plus an
  admin equivalent.
- `PUT /api/user/cases/{caseId}/sightings/{id}/verdict` `{verdict, publicArea}`: the family marks one.
- `PUT /api/user/cases/{caseId}/sighting-settings` `{areasHidden}`: the family hides or shows areas.
- `GET /api/v1/admin/sightings?verdict=UNCHECKED`: moderator queue; plus admin equivalents of marking and hiding.
- `GET /api/public/cases/{caseId}/sightings`: `{ last14Days: [{date, count}] , recent: [{seenOn, publicArea|null}] }`,
  credible only, and only while the case is public.

### Notifications

In-app types to the case's reporter, ids only, like `NEW_COMMENT`:
- `NEW_SIGHTING`: a sighting arrived on their case.
- `SIGHTING_VERDICT_CHANGED`: a moderator changed a verdict the family had set.

### Web

- Case page (missing cases): an "I saw them" button by the contact card opens a short form, with an optional photo
  picker (up to 3). Signed-out visitors go to
  login. After sending, the sender sees "Thanks — the family and moderators will check it" and their own sightings'
  states.
- The rail's Sightings panel shows the real bars and the credible list (dates only when areas are hidden).
- Reporter's own case page: a Sightings section, unchecked first, with "Credible" (shows the editable public area) and
  "Not credible", and the hide-areas switch.
- Admin: a Sightings queue page with the same actions.

### Tests

- E2E: a user sends a sighting, it is not public, the family marks it credible with an edited area, and the bars and
  list show it, but its photo is never public; a moderator marks one from the queue; a moderator overrules the family and the family is told; hidden
  areas show dates only; the sender sees "Checked" but not the verdict.
- Backend: who can read and mark (route matrix and 404 for strangers), sighting photos refused by the public photo
  endpoint and to strangers, only the sender's own unattached photos attach, validation and dates, audit rows, rate limit,
  verdict changes, retention deletion, OpenAPI contract.

## Left to the builder

Endpoint names and response shapes, the admin page layout, the exact form copy, and how a sender's account deletion
treats their sightings (follow what comments do).

## As built

Where the build differs from the design above:

- Routes: the sender's own sightings are `GET /api/user/cases/{caseId}/sightings/mine`. The family and admin routes each have a
  `GET .../sighting-settings` beside the `PUT`. Sighting photos are `.../photos/{fileId}/url` routes that return
  signed-link JSON, not redirects, like case evidence.
- The moderator queue scan is bounded at 5 batches per request, because sightings on frozen cases stay unchecked. A
  page can be short, or empty, with `hasNext` true; the client follows `nextCursor`.
- The public `recent` list is limited to the same 14 days as the bars (`seen_on` from today minus 13 to today in
  Accra), at most 10, newest first. A credible sighting older than that is counted and listed nowhere.
- A send with a duplicate or null photo id returns 400.
- `SIGHTING_PHOTO` was added to the public upload purpose enum, which widens the API (the file-purpose and
  notification-type response enums), so the `API contract` check may need the `api-breaking-approved` label.
- The family's case page shows the Sightings section for any case that was ever approved, taken-down ones included.
  When the case is not open it is read-only: no mark buttons and no hide-areas switch.

