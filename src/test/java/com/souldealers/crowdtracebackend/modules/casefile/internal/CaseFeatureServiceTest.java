package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureResponse;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseLifecycleService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseQueryService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.FeatureCaseRequest;
import com.souldealers.crowdtracebackend.modules.casefile.HomeCasesService;
import com.souldealers.crowdtracebackend.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.crowdtracebackend.modules.casefile.RestoreCaseRequest;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.TakeDownCaseRequest;
import com.souldealers.crowdtracebackend.modules.casefile.UpdateCaseStatusRequest;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.ConflictException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class CaseFeatureServiceTest extends CasePostgresTestSupport {
    @Autowired private CaseFeatureService features;
    @Autowired private CaseLifecycleService lifecycle;
    @Autowired private CaseQueryService queries;
    @Autowired private HomeCasesService home;
    @Autowired private CaseRecordRepository cases;
    @PersistenceContext private EntityManager entityManager;

    private long reporter;
    private String admin;
    private long adminId;

    @BeforeEach
    void setUp() {
        reporter = user("feature-reporter-" + System.nanoTime() + "@example.com");
        admin = "feature-admin-" + System.nanoTime() + "@example.com";
        adminId = jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, display_name, role, account_status)
                VALUES (?, 'x', 'Admin', 'SUPER_ADMIN', 'ACTIVE') RETURNING id""", Long.class, admin);
        actAs(admin, "SUPER_ADMIN");
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void featuringRecordsTheGrantForSevenDaysAndAnAuditEventReferencingIt() {
        long caseId = open("Abena Owusu");

        CaseFeatureResponse feature = features.feature(admin, caseId, new FeatureCaseRequest("  Family appeal  "));

        assertThat(feature.reason()).isEqualTo("Family appeal");
        assertThat(feature.featuredBy()).isEqualTo(adminId);
        assertThat(feature.expiresAt()).isEqualTo(feature.featuredAt().plusDays(7));
        assertThat(audit("CASE.FEATURED", caseId)).containsExactly(feature.id());
        assertThat(ids(home.getHome().featured())).containsExactly(caseId);
        assertThat(queries.getAdminCase(caseId).feature()).isEqualTo(feature);
    }

    @Test
    void aFifthFeatureIsRefusedAndTheRefusalNamesTheCasesHoldingTheSlots() {
        for (int i = 0; i < 4; i++) features.feature(admin, open("Holder " + i), new FeatureCaseRequest("Appeal"));

        assertThatThrownBy(() -> features.feature(admin, open("Fifth"), new FeatureCaseRequest("Appeal")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContainingAll("Holder 0", "Holder 1", "Holder 2", "Holder 3");
    }

    @Test
    void renewingWhenAllSlotsAreFullMovesOnlyTheExpiryAndKeepsThePlace() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        long renewed = open("Renewed");
        long oldGrant = grant(renewed, now.minusDays(3), now.plusDays(4));
        for (int i = 0; i < 3; i++) features.feature(admin, open("Other " + i), new FeatureCaseRequest("Appeal"));

        CaseFeatureResponse after = features.feature(admin, renewed, new FeatureCaseRequest("Still urgent"));

        assertThat(after.featuredAt()).isCloseTo(now.minusDays(3), within(1, ChronoUnit.SECONDS));
        assertThat(after.expiresAt()).isCloseTo(now.plusDays(7), within(5, ChronoUnit.SECONDS));
        assertThat(jdbc.queryForObject("SELECT ended_at IS NOT NULL FROM case_features WHERE id = ?",
                Boolean.class, oldGrant)).isTrue();
        assertThat(audit("CASE.FEATURE_RENEWED", renewed)).containsExactly(after.id());
        assertThat(ids(home.getHome().featured())).last().isEqualTo(renewed); // featured first, so shown last
    }

    @Test
    void expiredFeaturesDoNotHoldASlotAndAreReplacedByAFreshFeature() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        for (int i = 0; i < 4; i++) grant(open("Expired " + i), now.minusDays(9), now.minusDays(2));
        long caseId = open("Lapsed");
        grant(caseId, now.minusDays(10), now.minusDays(3));

        CaseFeatureResponse feature = features.feature(admin, caseId, new FeatureCaseRequest("Appeal"));

        assertThat(feature.featuredAt()).isCloseTo(now, within(5, ChronoUnit.SECONDS));
        assertThat(audit("CASE.FEATURED", caseId)).containsExactly(feature.id());
    }

    @Test
    void onlyApprovedMissingCasesCanBeFeatured() {
        long safe = cases.save(aCase(reporter).reviewStatus(ReviewStatus.APPROVED).caseStatus(CaseStatus.FOUND_SAFE)
                .submittedAt(at(1)).approvedAt(at(2)).resolvedAt(at(3)).build()).getId();
        long pending = cases.save(aCase(reporter).submittedAt(at(1)).build()).getId();

        for (long caseId : List.of(safe, pending)) {
            assertThatThrownBy(() -> features.feature(admin, caseId, new FeatureCaseRequest("Appeal")))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Test
    void resolvingEndsTheFeatureAndReopeningDoesNotBringItBack() {
        long caseId = open("Resolved");
        features.feature(admin, caseId, new FeatureCaseRequest("Appeal"));

        lifecycle.updateStatusAsAdmin(admin, caseId, new UpdateCaseStatusRequest(version(caseId), CaseStatus.FOUND_SAFE));
        lifecycle.updateStatusAsAdmin(admin, caseId, new UpdateCaseStatusRequest(version(caseId), CaseStatus.MISSING));

        assertThat(queries.getAdminCase(caseId).feature()).isNull();
        assertThat(home.getHome().featured()).isEmpty();
    }

    @Test
    void takingDownEndsTheFeatureAndRestoringDoesNotBringItBack() {
        long caseId = open("Taken Down");
        features.feature(admin, caseId, new FeatureCaseRequest("Appeal"));

        lifecycle.takeDownAsAdmin(admin, caseId, new TakeDownCaseRequest(version(caseId), "Duplicate"));
        lifecycle.restoreAsAdmin(admin, caseId, new RestoreCaseRequest(version(caseId)));

        assertThat(queries.getAdminCase(caseId).feature()).isNull();
        assertThat(home.getHome().featured()).isEmpty();
    }

    @Test
    void unfeaturingEndsTheFeatureWithAnAuditEventAndCannotRepeat() {
        long caseId = open("Unfeatured");
        CaseFeatureResponse feature = features.feature(admin, caseId, new FeatureCaseRequest("Appeal"));

        features.unfeature(admin, caseId);

        assertThat(audit("CASE.UNFEATURED", caseId)).containsExactly(feature.id());
        assertThat(home.getHome().featured()).isEmpty();
        assertThatThrownBy(() -> features.unfeature(admin, caseId)).isInstanceOf(ConflictException.class);
    }

    @Test
    void reasonIsRequiredAndShort() {
        long caseId = open("Reasonless");
        assertThatThrownBy(() -> features.feature(admin, caseId, new FeatureCaseRequest("   ")))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> features.feature(admin, caseId, new FeatureCaseRequest("x".repeat(201))))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void moderatorsCannotFeatureOrUnfeature() {
        long caseId = open("Guarded");
        actAs("moderator@example.com", "MODERATOR");

        assertThatThrownBy(() -> features.feature(admin, caseId, new FeatureCaseRequest("Appeal")))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> features.unfeature(admin, caseId)).isInstanceOf(AccessDeniedException.class);
    }

    private long open(String name) {
        return cases.save(aCase(reporter).fullName(name).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).lastSeenDate(LocalDate.of(2026, 11, 1)).submittedAt(at(1))
                .approvedAt(at(2)).build()).getId();
    }

    private long grant(long caseId, LocalDateTime featuredAt, LocalDateTime expiresAt) {
        return jdbc.queryForObject("""
                INSERT INTO case_features (case_id, featured_by, reason, featured_at, granted_at, expires_at)
                VALUES (?, ?, 'Earlier appeal', ?, ?, ?) RETURNING id""", Long.class, caseId, adminId, featuredAt,
                featuredAt, expiresAt);
    }

    private long version(long caseId) {
        entityManager.flush();
        return cases.findById(caseId).orElseThrow().getVersion();
    }

    private List<Long> audit(String action, long caseId) {
        return jdbc.queryForList("SELECT (metadata ->> 'featureId')::bigint FROM audit_events "
                + "WHERE action = ? AND target_id = ? ORDER BY id", Long.class, action, caseId);
    }

    private static void actAs(String email, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(email, null, authority));
    }

    private static List<Long> ids(List<PublicCaseSummaryResponse> summaries) {
        return summaries.stream().map(PublicCaseSummaryResponse::id).toList();
    }
}
