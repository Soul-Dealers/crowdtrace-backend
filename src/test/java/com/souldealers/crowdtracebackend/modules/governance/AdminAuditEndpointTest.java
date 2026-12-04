package com.souldealers.crowdtracebackend.modules.governance;

import com.jayway.jsonpath.JsonPath;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.UserRoles;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AdminAuditEndpointTest extends ReviewDecisionTestSupport {
    private static final String BASE = "/api/v1/admin/audit-events";
    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 1, 12, 0);

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    private String adminEmail;
    private long adminId;
    private String admin;

    @BeforeEach
    void superAdmin() {
        adminEmail = email("audit-admin");
        adminId = actor(adminEmail, UserRoles.SUPER_ADMIN);
        admin = token(adminEmail);
    }

    private String token(String email) {
        return "Bearer " + jwt.generateToken(new SecurityUser(users.findByEmail(email).orElseThrow()));
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", token);
    }

    @Test
    void onlySuperAdminsCanSearch() throws Exception {
        String moderatorEmail = email("audit-mod");
        actor(moderatorEmail, UserRoles.MODERATOR);

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(as(get(BASE), token(moderatorEmail))).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE + "/actions"), token(moderatorEmail))).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE), admin)).andExpect(status().isOk());
    }

    @Test
    void pagesNewestFirstAcrossTiesWithoutGapsOrRepeats() throws Exception {
        long target = uniqueId();
        List<Long> tied = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tied.add(event(adminId, "SUPER_ADMIN", "USER.DEACTIVATED", "USER", target, T));
        }
        long older = event(adminId, "SUPER_ADMIN", "USER.DEACTIVATED", "USER", target, T.minusHours(1));
        List<Long> expected = new ArrayList<>(tied.reversed());
        expected.add(older);

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        boolean hasNext;
        do {
            MockHttpServletRequestBuilder request = get(BASE).param("targetType", "USER")
                    .param("targetId", String.valueOf(target)).param("size", "2");
            if (cursor != null) {
                request.param("cursor", cursor);
            }
            String body = body(request);
            List<Number> ids = JsonPath.read(body, "$.data.content[*].id");
            ids.forEach(id -> seen.add(id.longValue()));
            hasNext = JsonPath.read(body, "$.data.hasNext");
            cursor = hasNext ? JsonPath.read(body, "$.data.nextCursor") : null;
        } while (hasNext);

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void eachFilterNarrows() throws Exception {
        long target = uniqueId();
        String moderatorEmail = email("audit-actor");
        long moderator = actor(moderatorEmail, UserRoles.MODERATOR);
        long approved = event(moderator, "MODERATOR", "CASE.APPROVED", "CASE", target, T);
        long takenDown = event(adminId, "SUPER_ADMIN", "CASE.TAKEN_DOWN", "CASE", target, T.plusHours(1));
        long purged = event(null, "SYSTEM", "RETENTION.CASE_SENSITIVE_DATA_PURGED", "CASE", target, T.plusHours(2));

        assertThat(ids(scoped(target).param("action", "CASE.APPROVED").param("action", "CASE.TAKEN_DOWN")))
                .containsExactly(takenDown, approved);
        assertThat(ids(scoped(target).param("actor", moderatorEmail.toUpperCase(Locale.ROOT))))
                .containsExactly(approved);
        assertThat(ids(scoped(target).param("actor", "SYSTEM"))).containsExactly(purged);
        assertThat(ids(scoped(target).param("actorRole", "SUPER_ADMIN").param("actorRole", "SYSTEM")))
                .containsExactly(purged, takenDown);
        assertThat(ids(scoped(target).param("from", "2026-11-01T13:00:00").param("to", "2026-11-01T14:00:00")))
                .containsExactly(takenDown);
        assertThat(ids(get(BASE).param("id", String.valueOf(approved)))).containsExactly(approved);
        assertThat(ids(scoped(target).param("actor", "missing-" + uniqueId() + "@example.com"))).isEmpty();

        String body = body(get(BASE).param("id", String.valueOf(approved)));
        assertThat((String) JsonPath.read(body, "$.data.content[0].actorEmail")).isEqualTo(moderatorEmail);
        assertThat((String) JsonPath.read(body, "$.data.content[0].actorRole")).isEqualTo("MODERATOR");
        assertThat((String) JsonPath.read(body, "$.data.content[0].metadata.reviewId")).isEqualTo("1");
        assertThat((Object) JsonPath.read(body, "$.data.content[0].correctedBy")).isNull();
        assertThat((Object) JsonPath.read(body(get(BASE).param("id", String.valueOf(purged))),
                "$.data.content[0].actorEmail")).isNull();
    }

    @Test
    void userTargetsCarryTheTargetEmailOthersDoNot() throws Exception {
        String targetEmail = email("audit-target");
        long target = actor(targetEmail, UserRoles.REGISTERED_USER);
        long onUser = event(adminId, "SUPER_ADMIN", "USER.DEACTIVATED", "USER", target, T);
        long onCase = event(adminId, "SUPER_ADMIN", "CASE.TAKEN_DOWN", "CASE", target, T);

        assertThat((String) JsonPath.read(body(get(BASE).param("id", String.valueOf(onUser))),
                "$.data.content[0].targetEmail")).isEqualTo(targetEmail);
        assertThat((Object) JsonPath.read(body(get(BASE).param("id", String.valueOf(onCase))),
                "$.data.content[0].targetEmail")).isNull();
    }

    @Test
    void caseHistoryIncludesEventsOnItsFilesEvenDeletedOnes() throws Exception {
        long caseId = pendingCaseWithReport().getId();
        long otherCase = pendingCaseWithReport().getId();
        long liveFile = file(caseId, null);
        long deletedFile = file(caseId, T);
        long otherFile = file(otherCase, null);
        long onCase = event(adminId, "SUPER_ADMIN", "CASE.TAKEN_DOWN", "CASE", caseId, T);
        long onLive = event(adminId, "SUPER_ADMIN", "CASE_FILE.PRIVATE_ACCESS_GRANTED", "CASE_FILE", liveFile,
                T.plusMinutes(1));
        long onDeleted = event(null, "SYSTEM", "RETENTION.CASE_FILE_DELETED", "CASE_FILE", deletedFile,
                T.plusMinutes(2));
        event(adminId, "SUPER_ADMIN", "CASE_FILE.PRIVATE_ACCESS_GRANTED", "CASE_FILE", otherFile, T);
        event(adminId, "SUPER_ADMIN", "CASE.TAKEN_DOWN", "CASE", otherCase, T);

        assertThat(ids(get(BASE).param("caseId", String.valueOf(caseId)).param("to", "2027-01-01T00:00:00")))
                .containsExactly(onDeleted, onLive, onCase);
    }

    @Test
    void correctedEventPointsAtItsCorrection() throws Exception {
        long original = event(adminId, "SUPER_ADMIN", "USER.DEACTIVATED", "USER", uniqueId(), T);
        long correction = event(adminId, "SUPER_ADMIN", "AUDIT_EVENT.CORRECTED", "AUDIT_EVENT", original,
                T.plusMinutes(5));

        String body = body(get(BASE).param("id", String.valueOf(original)));
        assertThat(((Number) JsonPath.read(body, "$.data.content[0].correctedBy")).longValue()).isEqualTo(correction);
    }

    @Test
    void targetIdNeedsTargetTypeAndBadValuesAreRejected() throws Exception {
        mvc.perform(as(get(BASE).param("targetId", "1"), admin)).andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE).param("actorRole", "ROOT"), admin)).andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE).param("from", "2026-11-02T00:00:00").param("to", "2026-11-01T00:00:00"), admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void actionsListsEveryRecordableAction() throws Exception {
        mvc.perform(as(get(BASE + "/actions"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@ == 'CASE.APPROVED')]").exists())
                .andExpect(jsonPath("$.data[?(@ == 'USER.ROLE_CHANGED')]").exists());
    }

    // --- helpers ---

    private MockHttpServletRequestBuilder scoped(long caseTarget) {
        return get(BASE).param("targetType", "CASE").param("targetId", String.valueOf(caseTarget));
    }

    private String body(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(as(request, admin)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
    }

    private List<Long> ids(MockHttpServletRequestBuilder request) throws Exception {
        List<Number> ids = JsonPath.read(body(request), "$.data.content[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private static long uniqueId() {
        return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
    }

    private long event(Long actorId, String role, String action, String targetType, long targetId,
                       LocalDateTime at) {
        return jdbc.queryForObject("""
                INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, metadata, occurred_at)
                VALUES (?, ?, ?, ?, ?, '{"reviewId":"1"}'::jsonb, ?) RETURNING id
                """, Long.class, actorId, role, action, targetType, targetId, Timestamp.valueOf(at));
    }

    private long file(long caseId, LocalDateTime deletedAt) {
        return jdbc.queryForObject("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, attached_at, deleted_at)
                VALUES (?, ?, 'PHOTO', 'PUBLIC', ?, 'image/jpeg', 10, ?, now(), ?) RETURNING id
                """, Long.class, caseId, reporter, "audit/" + System.nanoTime(), "a".repeat(64),
                deletedAt == null ? null : Timestamp.valueOf(deletedAt));
    }
}
