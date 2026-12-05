# Moderator guide

For Moderators and Super Admins using the admin screens of the web app. Every action below is recorded in the
audit log with your account and cannot be edited or deleted, so write reasons a colleague could understand later.

## Roles

| Role | Can |
|---|---|
| Moderator | Review new reports, moderate reported comments, change case status and closing statements, take cases down and restore them, approve or reject verification requests. |
| Super Admin | Everything a Moderator can, plus: manage users (make Moderators, deactivate accounts), revoke or grant verification badges, open the retention preview. |

The first Super Admin is made on the server (`launch.md` § 4). After that, Super Admins grant roles from **Users**.

## Daily work

1. **Review** (`/admin/review`): new reports wait here and are not public until approved. Open a report, check
   the details and photos (photo links expire after a few minutes; reopen to refresh), check the possible
   duplicates shown, then **Approve** or **Reject** with a reason. Rejected reports are never published.
2. **Reported comments** (`/admin/moderation/comments`): **Remove** a comment that breaks the rules (the author
   is told), or **Keep** it to dismiss the reports.
3. **Verifications** (`/admin/verifications`): approve or reject requests for a badge (police, subject-matter
   expert and so on) after checking the evidence outside the app. Only a Super Admin can revoke a badge.

## Finding a case (`/admin/cases`)

**All Cases** lists every case in any state. Search by case number or 3+ letters of a name, sort by any of its
dates, and open **Filters** for review state, outcome, region, age, flags and a range on each date. Sorting by
published, resolved or closed date lists only cases that have that date. The address bar keeps your filters, so
you can bookmark a view or send it to a colleague. Super Admins can also search by the reporter's email.

## Analytics (`/admin/analytics`)

**Analytics** shows how the platform is doing for a range (last 7, 30 or 90 days, this quarter, or your own
dates) and optionally one region: cases submitted, approved and rejected, review time, resolutions, comments and
reports, notifications and retention runs, with a trend chart per section. It shows counts only, never names or
text. Status emails, deliveries and retention always cover all regions and are marked so. "Now" figures are the
current state and ignore the range. The address bar keeps the range and region.

## The audit log (`/admin/audit`, Super Admin)

**Audit Log** shows every recorded action, newest first, and never changes. Filter by action, who did it (or
"the system" for scheduled jobs and scripts), role, target and date. **History** on a case page opens that
case's events, including access to its files. A row marked **Corrected** links to the event that corrects it.

## Case changes (`/admin/cases/<id>`)

- **Status:** move a case on (for example to found safe) and add the closing statement the public sees.
- **Take down:** hides a published case immediately, with a reason (legal request, safety, wrong information).
  Use it first and discuss after when a case might put someone at risk.
- **Restore:** republishes a taken-down case.

## When something is wrong

- The admin screens fail to load or actions fail: tell the operator on call (`incident.md`), and note what you
  were doing and when. Do not repeat an action many times; the result may simply be delayed.
- You made a mistake: decisions cannot be undone in the app, and the audit log keeps every one.
  - A case published by mistake: **Take down** at once, with the reason.
  - A case taken down by mistake: **Restore** it.
  - A report rejected, or a comment removed, by mistake: there is no way back from the admin screens. Tell a
    Super Admin with the case or comment link; the reporter can submit again.
- Someone asks for their data to be deleted, or a legal request arrives: pass it to a Super Admin; do not act
  on it alone.

## Retention

Sensitive details and report photos are deleted automatically once a case's retention window has passed.
Moderators do not need to do anything; Super Admins follow `retention-recovery.md`.
