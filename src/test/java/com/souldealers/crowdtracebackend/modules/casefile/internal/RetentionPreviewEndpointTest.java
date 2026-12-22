package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.Gender;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseRecord;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.files.StorageKey;
import com.souldealers.crowdtracebackend.shared.JwtService;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.modules.identity.UserRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RetentionPreviewEndpointTest extends CasePostgresTestSupport {
    private static final String PREVIEW = "/api/v1/admin/retention/preview";

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private CaseRecordRepository cases;

    @BeforeEach
    void empty() {
        // Each test owns the table: mark everything earlier as already cleaned.
        jdbc.update("UPDATE cases SET sensitive_data_deleted_at = now() WHERE sensitive_data_deleted_at IS NULL");
    }

    private long resolvedLongAgo() {
        LocalDateTime longAgo = LocalDateTime.now().minusYears(2);
        CaseRecord saved = cases.saveAndFlush(CaseRecord.builder().reporterId(user(email("reporter")))
                .fullName("Kofi Mensah").age(40).gender(Gender.MALE).lastSeenDate(LocalDate.now().minusYears(3))
                .region(GhanaRegion.GREATER_ACCRA).lastSeenLocation("Accra").physicalDescription("Short")
                .clothing("Blue shirt").circumstances("Went to work").publicContactNumber("+233200000002")
                .reviewStatus(ReviewStatus.APPROVED).caseStatus(CaseStatus.CLOSED).approvedAt(longAgo.minusDays(1))
                .resolvedAt(longAgo).closedAt(longAgo).submittedAt(longAgo.minusYears(1))
                .createdAt(longAgo.minusYears(1)).updatedAt(longAgo).build());
        return saved.getId();
    }

    private long rejectedLongAgo() {
        long id = cases.saveAndFlush(CaseRecord.builder().reporterId(user(email("reporter"))).fullName("Esi Boateng")
                .age(25).gender(Gender.FEMALE).lastSeenDate(LocalDate.now().minusMonths(2))
                .region(GhanaRegion.CENTRAL).lastSeenLocation("Cape Coast").physicalDescription("Slim")
                .clothing("Green top").circumstances("Unknown").publicContactNumber("+233200000003")
                .reviewStatus(ReviewStatus.REJECTED).submittedAt(LocalDateTime.now().minusMonths(1))
                .createdAt(LocalDateTime.now().minusMonths(1)).updatedAt(LocalDateTime.now().minusMonths(1))
                .build()).getId();
        jdbc.update("INSERT INTO case_reviews (case_id, reviewer_id, decision, review_source, review_notes, created_at) "
                + "VALUES (?, ?, 'REJECTED', 'HUMAN', 'Not enough detail', ?)", id, user(email("moderator")),
                LocalDateTime.now().minusDays(10));
        return id;
    }

    @Test
    void superAdminSeesDueCasesWithTotals() throws Exception {
        long resolved = resolvedLongAgo();
        long rejected = rejectedLongAgo();

        mvc.perform(get(PREVIEW).header("Authorization", token(UserRoles.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("DRY_RUN"))
                .andExpect(jsonPath("$.data.totals.RESOLVED").value(1))
                .andExpect(jsonPath("$.data.totals.TAKEN_DOWN").value(0))
                .andExpect(jsonPath("$.data.totals.REJECTED").value(1))
                .andExpect(jsonPath("$.data.cases", hasSize(2)))
                .andExpect(jsonPath("$.data.cases[0].caseId").value(resolved))
                .andExpect(jsonPath("$.data.cases[0].reason").value("RESOLVED"))
                .andExpect(jsonPath("$.data.cases[1].caseId").value(rejected))
                .andExpect(jsonPath("$.data.cutoffs.rejectedBefore").exists())
                .andExpect(jsonPath("$.data.pendingObjectRemovals").value(0));
    }

    @Test
    void moderatorIsForbidden() throws Exception {
        mvc.perform(get(PREVIEW).header("Authorization", token(UserRoles.MODERATOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get(PREVIEW)).andExpect(status().isUnauthorized());
    }

    @Test
    void responseCarriesNoSensitiveValues() throws Exception {
        long id = resolvedLongAgo();
        jdbc.update("INSERT INTO case_sensitive_details (case_id, reporter_relationship, medical_conditions) "
                + "VALUES (?, 'Brother', 'Diabetes')", id);
        String key = StorageKey.generate(CaseFilePurpose.REPORT).value();
        jdbc.update("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, uploaded_at, attached_at)
                VALUES (?, (SELECT reporter_id FROM cases WHERE id = ?), 'REPORT', 'PRIVATE', ?, 'application/pdf',
                    10, ?, now(), now())""", id, id, key, "b".repeat(64));

        String body = mvc.perform(get(PREVIEW).header("Authorization", token(UserRoles.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cases[0].hasDetails").value(true))
                .andExpect(jsonPath("$.data.cases[0].reportFiles").value(1))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("Brother", "Diabetes", key, "Kofi Mensah", "application/pdf");
    }

    private String token(UserRoles role) {
        String email = email(role.name().toLowerCase());
        jdbc.update("INSERT INTO users (email, password_hash, display_name, role, account_status) "
                + "VALUES (?, 'x', 'Actor', ?, 'ACTIVE')", email, role.name());
        return "Bearer " + jwt.generateToken(new SecurityUser(users.findByEmail(email).orElseThrow()));
    }

    private static String email(String role) {
        return "retention-" + role + "-" + UUID.randomUUID() + "@example.com";
    }
}
