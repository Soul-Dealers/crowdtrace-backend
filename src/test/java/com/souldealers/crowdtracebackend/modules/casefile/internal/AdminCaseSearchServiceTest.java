package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseListItem;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchQuery;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchService;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSort;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.Gender;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.shared.CursorResponse;
import com.souldealers.crowdtracebackend.shared.SortDirection;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.lang.reflect.RecordComponent;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@WithMockUser(authorities = "MODERATOR")
class AdminCaseSearchServiceTest extends CasePostgresTestSupport {

    @Autowired
    private AdminCaseSearchService search;

    /** A seeded row with every sortable value, so the expected order is computed independently of SQL. */
    private record Seeded(long id, LocalDateTime submitted, LocalDateTime approved, LocalDateTime resolved,
                          LocalDateTime closed, LocalDateTime updated, LocalDate lastSeen) {
        Comparable<?> value(AdminCaseSort sort) {
            return switch (sort) {
                case SUBMITTED -> submitted;
                case PUBLISHED -> approved;
                case RESOLVED -> resolved;
                case CLOSED -> closed;
                case UPDATED -> updated;
                case LAST_SEEN -> lastSeen;
            };
        }
    }

    @Test
    void pagesEveryRowExactlyOnceForEverySortAndDirection() {
        long reporter = user("walk@example.com");
        Random random = new Random(35);
        List<Seeded> seeded = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            // Few distinct values, so ties on the sort value cross page boundaries.
            LocalDateTime submitted = at(1 + random.nextInt(3));
            LocalDateTime updated = submitted.plusHours(random.nextInt(3));
            LocalDate lastSeen = LocalDate.of(2026, 9, 1 + random.nextInt(3));
            int state = random.nextInt(4);
            LocalDateTime approved = state == 0 ? null : submitted.plusDays(1 + random.nextInt(2));
            LocalDateTime resolved = state >= 2 ? approved.plusDays(1 + random.nextInt(2)) : null;
            LocalDateTime closed = state == 3 ? resolved.plusDays(random.nextInt(2)) : null;
            CaseStatus outcome = switch (state) {
                case 0 -> null;
                case 1 -> CaseStatus.MISSING;
                case 2 -> CaseStatus.FOUND_SAFE;
                default -> CaseStatus.CLOSED;
            };
            long id = insert(reporter, c -> {
                c.submitted = submitted;
                c.updated = updated;
                c.lastSeen = lastSeen;
                c.reviewStatus = state == 0 ? ReviewStatus.SUBMITTED : ReviewStatus.APPROVED;
                c.caseStatus = outcome;
                c.approved = approved;
                c.resolved = resolved;
                c.closed = closed;
            });
            seeded.add(new Seeded(id, submitted, approved, resolved, closed, updated, lastSeen));
        }

        for (AdminCaseSort sort : AdminCaseSort.values()) {
            for (SortDirection direction : SortDirection.values()) {
                @SuppressWarnings({"unchecked", "rawtypes"})
                Comparator<Seeded> order = Comparator.comparing(s -> (Comparable) s.value(sort));
                order = order.thenComparingLong(Seeded::id);
                if (direction == SortDirection.DESC) {
                    order = order.reversed();
                }
                List<Long> expected = seeded.stream().filter(s -> s.value(sort) != null).sorted(order)
                        .map(Seeded::id).toList();

                AdminCaseSearchQuery query = query(q -> {
                    q.sort = sort;
                    q.direction = direction;
                });
                List<Long> seen = new ArrayList<>();
                String cursor = null;
                CursorResponse<AdminCaseListItem> page;
                do {
                    page = search.search(query, cursor, 4);
                    page.content().forEach(item -> seen.add(item.id()));
                    cursor = page.nextCursor();
                } while (page.hasNext());

                assertThat(seen).as("%s %s", sort, direction).containsExactlyElementsOf(expected);
            }
        }
    }

    @Test
    void eachFilterNarrows() {
        long reporter = user("filters@example.com");
        long other = user("other@example.com");
        long base = insert(reporter, c -> { });
        long rejected = insert(reporter, c -> c.reviewStatus = ReviewStatus.REJECTED);
        long ashanti = insert(reporter, c -> c.region = GhanaRegion.ASHANTI);
        long female = insert(reporter, c -> c.gender = Gender.FEMALE);
        long minor = insert(reporter, c -> {
            c.priorityMinor = true;
            c.age = 12;
        });
        long duplicate = insert(reporter, c -> c.duplicateFlag = true);
        long otherReporter = insert(other, c -> { });
        long found = insert(reporter, c -> {
            c.reviewStatus = ReviewStatus.APPROVED;
            c.caseStatus = CaseStatus.FOUND_SAFE;
            c.approved = at(5);
            c.resolved = at(8);
        });
        long closed = insert(reporter, c -> {
            c.reviewStatus = ReviewStatus.APPROVED;
            c.caseStatus = CaseStatus.CLOSED;
            c.approved = at(5);
            c.resolved = at(9);
            c.closed = at(10);
        });
        long lateSeen = insert(reporter, c -> c.lastSeen = LocalDate.of(2026, 9, 20));
        long late = insert(reporter, c -> {
            c.submitted = at(20);
            c.updated = at(21);
        });

        assertThat(ids(q -> q.reviewStatuses = Set.of(ReviewStatus.REJECTED))).containsExactly(rejected);
        assertThat(ids(q -> q.caseStatuses = Set.of(CaseStatus.FOUND_SAFE, CaseStatus.CLOSED)))
                .containsExactlyInAnyOrder(found, closed);
        assertThat(ids(q -> q.regions = Set.of(GhanaRegion.ASHANTI))).containsExactly(ashanti);
        assertThat(ids(q -> q.genders = Set.of(Gender.FEMALE))).containsExactly(female);
        assertThat(ids(q -> q.priorityMinor = true)).containsExactly(minor);
        assertThat(ids(q -> q.duplicateFlag = true)).containsExactly(duplicate);
        assertThat(ids(q -> {
            q.ageMin = 10;
            q.ageMax = 12;
        })).containsExactly(minor);
        assertThat(ids(q -> q.reporterId = other)).containsExactly(otherReporter);

        // Timestamp ranges: From inclusive, To exclusive.
        assertThat(ids(q -> {
            q.submittedFrom = at(20);
            q.submittedTo = at(21);
        })).containsExactly(late);
        assertThat(ids(q -> {
            q.submittedFrom = at(1);
            q.submittedTo = at(20);
        })).doesNotContain(late);
        assertThat(ids(q -> {
            q.updatedFrom = at(21);
            q.updatedTo = at(22);
        })).containsExactly(late);
        assertThat(ids(q -> {
            q.publishedFrom = at(5);
            q.publishedTo = at(6);
        })).containsExactlyInAnyOrder(found, closed);
        assertThat(ids(q -> {
            q.resolvedFrom = at(8);
            q.resolvedTo = at(9);
        })).containsExactly(found);
        assertThat(ids(q -> {
            q.closedFrom = at(10);
            q.closedTo = at(10).plusNanos(1_000);
        })).containsExactly(closed);
        // Last-seen dates: both ends inclusive.
        assertThat(ids(q -> {
            q.lastSeenFrom = LocalDate.of(2026, 9, 20);
            q.lastSeenTo = LocalDate.of(2026, 9, 20);
        })).containsExactly(lateSeen);
        assertThat(ids(q -> q.lastSeenTo = LocalDate.of(2026, 9, 19))).doesNotContain(lateSeen).contains(base);
    }

    @Test
    void qMatchesIdOrNameLiterally() {
        long reporter = user("q@example.com");
        long smith = insert(reporter, c -> c.fullName = "500 Smith");
        long percent = insert(reporter, c -> c.fullName = "Ama 50% Owusu");
        long underscore = insert(reporter, c -> c.fullName = "Yaw a_b Boateng");
        insert(reporter, c -> c.fullName = "Yaw axb Boateng");

        assertThat(ids(q -> q.q = String.valueOf(smith))).containsExactly(smith);
        assertThat(ids(q -> q.q = "50%")).containsExactly(percent);
        assertThat(ids(q -> q.q = "a_b")).containsExactly(underscore);
        assertThat(ids(q -> q.q = "  SMITH ")).containsExactly(smith);
        assertThatThrownBy(() -> query(q -> q.q = "ab")).isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsInvertedRanges() {
        assertThatThrownBy(() -> query(q -> {
            q.ageMin = 20;
            q.ageMax = 10;
        })).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> query(q -> {
            q.submittedFrom = at(5);
            q.submittedTo = at(4);
        })).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> query(q -> {
            q.lastSeenFrom = LocalDate.of(2026, 9, 2);
            q.lastSeenTo = LocalDate.of(2026, 9, 1);
        })).isInstanceOf(ValidationException.class);
    }

    @Test
    void listItemCarriesNoSensitiveFields() {
        assertThat(Arrays.stream(AdminCaseListItem.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactlyInAnyOrder("id", "fullName", "age", "gender", "region", "reviewStatus",
                        "caseStatus", "priorityMinor", "duplicateFlag", "submittedAt", "approvedAt", "resolvedAt",
                        "closedAt", "updatedAt", "lastSeenDate");
    }

    @Test
    void fileIdsOfIncludesDeletedFiles() {
        long reporter = user("files@example.com");
        long caseId = insert(reporter, c -> { });
        long otherCase = insert(reporter, c -> { });
        long live = file(reporter, caseId, null);
        long deleted = file(reporter, caseId, at(3));
        file(reporter, otherCase, null);

        assertThat(search.fileIdsOf(caseId)).containsExactlyInAnyOrder(live, deleted);
    }

    // --- helpers ---

    private static final class CaseRow {
        String fullName = "Kofi Mensah";
        int age = 30;
        Gender gender = Gender.MALE;
        GhanaRegion region = GhanaRegion.GREATER_ACCRA;
        ReviewStatus reviewStatus = ReviewStatus.SUBMITTED;
        CaseStatus caseStatus;
        boolean priorityMinor;
        boolean duplicateFlag;
        LocalDateTime submitted = at(1);
        LocalDateTime approved;
        LocalDateTime resolved;
        LocalDateTime closed;
        LocalDateTime updated = at(1);
        LocalDate lastSeen = LocalDate.of(2026, 9, 1);
    }

    private long insert(long reporterId, Consumer<CaseRow> customize) {
        CaseRow c = new CaseRow();
        customize.accept(c);
        return jdbc.queryForObject("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status, case_status,
                    priority_minor, duplicate_flag, submitted_at, approved_at, resolved_at, closed_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'Madina', 'Slim', 'Blue shirt', 'Did not return', '+233200000000',
                    ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, reporterId, c.fullName, c.age, c.gender.name(), c.lastSeen, c.region.name(),
                c.reviewStatus.name(), c.caseStatus == null ? null : c.caseStatus.name(), c.priorityMinor,
                c.duplicateFlag, ts(c.submitted), ts(c.approved), ts(c.resolved), ts(c.closed), ts(c.updated));
    }

    private long file(long uploader, long caseId, LocalDateTime deletedAt) {
        return jdbc.queryForObject("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, attached_at, deleted_at)
                VALUES (?, ?, 'PHOTO', 'PUBLIC', ?, 'image/jpeg', 10, ?, now(), ?) RETURNING id
                """, Long.class, caseId, uploader, "k/" + System.nanoTime(), "a".repeat(64), ts(deletedAt));
    }

    private static Timestamp ts(LocalDateTime value) {
        return value == null ? null : Timestamp.valueOf(value);
    }

    private static final class QueryBuilder {
        AdminCaseSort sort;
        SortDirection direction;
        Set<ReviewStatus> reviewStatuses;
        Set<CaseStatus> caseStatuses;
        Set<GhanaRegion> regions;
        Set<Gender> genders;
        Boolean priorityMinor;
        Boolean duplicateFlag;
        Integer ageMin;
        Integer ageMax;
        LocalDateTime submittedFrom, submittedTo, publishedFrom, publishedTo, resolvedFrom, resolvedTo,
                closedFrom, closedTo, updatedFrom, updatedTo;
        LocalDate lastSeenFrom, lastSeenTo;
        String q;
        Long reporterId;
    }

    private static AdminCaseSearchQuery query(Consumer<QueryBuilder> customize) {
        QueryBuilder b = new QueryBuilder();
        customize.accept(b);
        return new AdminCaseSearchQuery(b.sort, b.direction, b.reviewStatuses, b.caseStatuses, b.regions,
                b.genders, b.priorityMinor, b.duplicateFlag, b.ageMin, b.ageMax, b.submittedFrom, b.submittedTo,
                b.publishedFrom, b.publishedTo, b.resolvedFrom, b.resolvedTo, b.closedFrom, b.closedTo,
                b.updatedFrom, b.updatedTo, b.lastSeenFrom, b.lastSeenTo, b.q, b.reporterId);
    }

    private List<Long> ids(Consumer<QueryBuilder> customize) {
        return search.search(query(customize), null, 100).content().stream().map(AdminCaseListItem::id).toList();
    }
}
