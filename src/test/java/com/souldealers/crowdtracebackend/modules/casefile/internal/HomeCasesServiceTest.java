package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.HomeCasesService;
import com.souldealers.crowdtracebackend.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.crowdtracebackend.modules.casefile.PublicHomeResponse;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HomeCasesServiceTest extends CasePostgresTestSupport {
    private static final LocalDate OLD = LocalDate.of(2025, 1, 1);

    @Autowired private HomeCasesService home;
    @Autowired private CaseRecordRepository cases;
    @PersistenceContext private EntityManager entityManager;
    private long reporter;
    private LocalDateTime now;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        reporter = user("home-" + System.nanoTime() + "@example.com");
        now = LocalDateTime.now(ZoneOffset.UTC);
        today = now.toLocalDate();
    }

    @Test
    void sectionsFollowTheirRulesAndNoCaseAppearsTwice() {
        // Featured cases are the newest last seen, so "Recently missing" must skip them.
        long olderFeature = open("Featured One", today, 1);
        long newerFeature = open("Featured Two", today, 2);
        grant(olderFeature, now.minusDays(2), now.plusDays(5));
        grant(newerFeature, now.minusDays(1), now.plusDays(6));
        List<Long> byLastSeen = new ArrayList<>();
        for (int i = 0; i < 14; i++) byLastSeen.add(open("Open " + i, today.minusDays(1 + i), 3 + i));
        List<Long> foundSafe = new ArrayList<>();
        for (int i = 0; i < 5; i++) foundSafe.add(resolved("Safe " + i, CaseStatus.FOUND_SAFE, now.minusHours(i)));
        resolved("Deceased", CaseStatus.FOUND_DECEASED, now);
        cases.save(aCase(reporter).fullName("Taken Down").reviewStatus(ReviewStatus.TAKEN_DOWN)
                .caseStatus(CaseStatus.MISSING).lastSeenDate(today).submittedAt(at(1)).approvedAt(at(1))
                .takedownReason("Duplicate").takenDownBy(reporter).takenDownAt(at(2)).build());

        PublicHomeResponse page = home.getHome();

        assertThat(ids(page.featured())).containsExactly(newerFeature, olderFeature);
        assertThat(ids(page.recentlyMissing())).containsExactlyElementsOf(byLastSeen.subList(0, 6));
        assertThat(page.stillMissing()).hasSize(6);
        assertThat(ids(page.recentlyFoundSafe())).containsExactlyElementsOf(foundSafe.subList(0, 4));
        assertThat(page.openCount()).isEqualTo(16);
        assertThat(page.foundSafeCount()).isEqualTo(5);
        List<Long> all = Stream.of(page.featured(), page.recentlyMissing(), page.stillMissing(),
                page.recentlyFoundSafe()).flatMap(List::stream).map(PublicCaseSummaryResponse::id).toList();
        assertThat(all).doesNotHaveDuplicates();
    }

    @Test
    void rotationPicksNeverRotatedFirstThenLongestWaitingThenOldestApproval() {
        for (int i = 0; i < 6; i++) open("Recent " + i, today.minusDays(i), 1); // fills "Recently missing"
        long rotatedYesterday = open("Yesterday", OLD, 2);
        long rotatedLongAgo = open("Long Ago", OLD, 3);
        long neverLate = open("Never Late", OLD, 9);
        long neverEarly = open("Never Early", OLD, 8);
        List<Long> neverMiddle = List.of(open("Never A", OLD.minusDays(1), 8), open("Never B", OLD.minusDays(2), 8));
        rotated(today.minusDays(1), rotatedYesterday);
        rotated(today.minusDays(10), rotatedLongAgo);
        rotated(today.minusDays(20), rotatedYesterday);

        List<Long> still = ids(home.getHome().stillMissing());

        // approved_at: neverEarly at 8h (id order breaks the tie among the three at 8h), neverLate at 9h.
        List<Long> never8 = Stream.concat(Stream.of(neverEarly), neverMiddle.stream()).sorted().toList();
        assertThat(still).containsExactly(never8.get(0), never8.get(1), never8.get(2), neverLate, rotatedLongAgo,
                rotatedYesterday);
    }

    @Test
    void laterRequestsReadTheStoredSetAndDropMembersThatAreNoLongerOpen() {
        for (int i = 0; i < 6; i++) open("Recent " + i, today.minusDays(i), 1);
        for (int i = 0; i < 6; i++) open("Old " + i, OLD, 2 + i);
        List<Long> first = ids(home.getHome().stillMissing());
        open("Newcomer", OLD, 0); // never rotated and oldest approval, but today's set is already picked
        foundSafe(first.get(2));

        List<Long> second = ids(home.getHome().stillMissing());

        List<Long> expected = new ArrayList<>(first);
        expected.remove(2);
        assertThat(second).containsExactlyElementsOf(expected);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM home_rotations WHERE rotation_date = ?", Integer.class,
                today)).isEqualTo(6);
    }

    @Test
    void expiredFeaturesAndFeaturesOnCasesNoLongerMissingNeverShow() {
        long expired = open("Expired", today, 1);
        long nowSafe = open("Now Safe", today, 2);
        grant(expired, now.minusDays(8), now.minusDays(1));
        grant(nowSafe, now.minusDays(1), now.plusDays(6));
        foundSafe(nowSafe);

        PublicHomeResponse page = home.getHome();

        assertThat(page.featured()).isEmpty();
        assertThat(ids(page.recentlyMissing())).containsExactly(expired);
        assertThat(ids(page.recentlyFoundSafe())).containsExactly(nowSafe);
    }

    private long open(String name, LocalDate lastSeen, int approvedHour) {
        return cases.save(aCase(reporter).fullName(name).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).lastSeenDate(lastSeen).submittedAt(at(0))
                .approvedAt(at(approvedHour)).build()).getId();
    }

    private long resolved(String name, CaseStatus status, LocalDateTime resolvedAt) {
        return cases.save(aCase(reporter).fullName(name).reviewStatus(ReviewStatus.APPROVED).caseStatus(status)
                .lastSeenDate(OLD).submittedAt(at(0)).approvedAt(at(1)).resolvedAt(resolvedAt).build()).getId();
    }

    /** Changes the row behind JPA's back, as another request would; the stale entities must not answer. */
    private void foundSafe(long caseId) {
        entityManager.flush();
        jdbc.update("UPDATE cases SET case_status = 'FOUND_SAFE', resolved_at = now() WHERE id = ?", caseId);
        entityManager.clear();
    }

    private void grant(long caseId, LocalDateTime featuredAt, LocalDateTime expiresAt) {
        jdbc.update("""
                INSERT INTO case_features (case_id, featured_by, reason, featured_at, granted_at, expires_at)
                VALUES (?, ?, 'Family appeal', ?, ?, ?)""", caseId, reporter, featuredAt, featuredAt, expiresAt);
    }

    private void rotated(LocalDate day, long caseId) {
        jdbc.update("INSERT INTO home_rotation_days (rotation_date, picked_at) VALUES (?, now()) "
                + "ON CONFLICT DO NOTHING", day);
        jdbc.update("INSERT INTO home_rotations (rotation_date, case_id, position) VALUES (?, ?, 0)", day, caseId);
    }

    private static List<Long> ids(List<PublicCaseSummaryResponse> summaries) {
        return summaries.stream().map(PublicCaseSummaryResponse::id).toList();
    }
}
