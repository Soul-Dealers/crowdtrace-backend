# Search suggestions

**Why:** people looking for someone should reach the case while typing, without going through a results page.

**What:** both name searches (top bar and Browse Cases) suggest up to 5 cases 300 ms after typing stops, from 3 letters.
Each shows photo, name, status, age and region, and opens that case. "See all results" or Enter runs the normal search.
Arrow keys move through the list and Esc closes it. Browse Cases suggestions follow the region, status and age filters.

**Approaches**
- Cases from the existing public search (picked): shows which "Ama Mensah" is which, and needs no API or database change.
- Names only: simpler list, but same-named people look alike and every case takes an extra click.
- A dedicated suggestions endpoint: more work, and nothing it returns is missing today.

**Not included:** matching misspelled names; a search bar in the phone header (its icon opens Browse Cases).
