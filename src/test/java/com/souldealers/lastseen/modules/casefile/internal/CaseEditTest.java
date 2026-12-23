package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.lastseen.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Editing a case: at once before approval, only after a moderator accepts it once the case is public. */
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CaseEditTest extends CasePostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserDetailsService users;

    private long reporterId;
    private String reporter;
    private String moderator;

    @BeforeEach
    void accounts() {
        String email = "edit-" + UUID.randomUUID() + "@example.com";
        reporterId = user(email);
        reporter = token(email);
        moderator = moderatorToken();
    }

    @Test
    void anEditBeforeApprovalAppliesAtOnceAndInvalidatesTheModeratorsOpenPage() throws Exception {
        long caseId = insertCase("SUBMITTED");
        long old = photo(reporterId, caseId);
        long added = photo(reporterId, null);

        edit(caseId, 0, "Kofi Mensah Jr", 12, List.of(added)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Kofi Mensah Jr"))
                .andExpect(jsonPath("$.data.photoIds").value((int) added))
                .andExpect(jsonPath("$.data.edit").doesNotExist());

        assertThat(jdbc.queryForObject("SELECT priority_minor FROM cases WHERE id = ?", Boolean.class, caseId)).isTrue();
        assertThat(deleted(old)).isTrue();
        assertThat(count("SELECT count(*) FROM case_edits WHERE case_id = ?", caseId)).isZero();
        assertThat(audits(caseId, "CASE.EDITED")).isEqualTo(1);
        mvc.perform(post("/api/v1/admin/review/cases/{id}/approve", caseId).header("Authorization", moderator)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedCaseVersion\":0}"))
                .andExpect(status().isConflict());
    }

    @Test
    void changingOnlyPhotosAlsoInvalidatesTheModeratorsOpenPage() throws Exception {
        long caseId = insertCase("SUBMITTED");
        edit(caseId, 0, "Kofi Mensah", 30, List.of(photo(reporterId, null))).andExpect(status().isOk());
        assertThat(version(caseId)).isPositive();
    }

    @Test
    void anEditOfAnApprovedCaseStaysHiddenUntilAModeratorAcceptsIt() throws Exception {
        long caseId = insertCase("APPROVED");
        long old = photo(reporterId, caseId);
        long added = photo(reporterId, null);

        edit(caseId, 0, "New Name", 31, List.of(added)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Kofi Mensah"))
                .andExpect(jsonPath("$.data.edit.status").value("PENDING"))
                .andExpect(jsonPath("$.data.edit.fullName").value("New Name"));

        publicCase(caseId).andExpect(jsonPath("$.data.fullName").value("Kofi Mensah"))
                .andExpect(jsonPath("$.data.photoIds").value((int) old));
        mvc.perform(get("/api/public/cases/{c}/photos/{f}", caseId, added)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/review/edits?size=50").header("Authorization", moderator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.caseId == " + caseId + ")]").exists());
        mvc.perform(get("/api/v1/admin/review/cases/{id}", caseId).header("Authorization", moderator))
                .andExpect(jsonPath("$.data.pendingEdit.fullName").value("New Name"));

        decide(caseId, "approve", editId(caseId), 0, null, moderator).andExpect(status().isNoContent());

        publicCase(caseId).andExpect(jsonPath("$.data.fullName").value("New Name"))
                .andExpect(jsonPath("$.data.photoIds").value((int) added));
        assertThat(deleted(old)).isTrue();
        assertThat(notified("CASE_EDIT_APPROVED")).isEqualTo(1);
        assertThat(audits(caseId, "CASE.EDIT_APPROVED")).isEqualTo(1);
    }

    @Test
    void aRejectedEditKeepsThePublicVersionAndTellsTheReporterWhy() throws Exception {
        long caseId = insertCase("APPROVED");
        long kept = photo(reporterId, caseId);
        long added = photo(reporterId, null);
        edit(caseId, 0, "New Name", 31, List.of(kept, added)).andExpect(status().isOk());

        decide(caseId, "reject", editId(caseId), 0, " ", moderator).andExpect(status().isBadRequest());
        decide(caseId, "reject", editId(caseId), 0, "That is a different person", moderator)
                .andExpect(status().isNoContent());

        publicCase(caseId).andExpect(jsonPath("$.data.fullName").value("Kofi Mensah"))
                .andExpect(jsonPath("$.data.photoIds").value((int) kept));
        mvc.perform(get("/api/user/cases/{id}", caseId).header("Authorization", reporter))
                .andExpect(jsonPath("$.data.edit.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.edit.note").value("That is a different person"));
        assertThat(deleted(added)).isTrue();
        assertThat(deleted(kept)).isFalse();
        assertThat(notified("CASE_EDIT_REJECTED")).isEqualTo(1);
    }

    @Test
    void aModeratorCannotAcceptAnEditThatWasReplacedAfterTheyOpenedIt() throws Exception {
        long caseId = insertCase("APPROVED");
        long firstPhoto = photo(reporterId, null);
        edit(caseId, 0, "First", 30, List.of(firstPhoto)).andExpect(status().isOk());
        long editId = editId(caseId);
        edit(caseId, 0, "Second", 30, List.of()).andExpect(status().isOk());

        decide(caseId, "approve", editId, 0, null, moderator).andExpect(status().isConflict());

        assertThat(editId(caseId)).isEqualTo(editId);
        assertThat(deleted(firstPhoto)).isTrue();
        publicCase(caseId).andExpect(jsonPath("$.data.fullName").value("Kofi Mensah"));
    }

    @Test
    void goingBackToThePublicVersionWithdrawsTheWaitingEdit() throws Exception {
        long caseId = insertCase("APPROVED");
        edit(caseId, 0, "Kofi Mensah", 30, List.of()).andExpect(status().isBadRequest());
        edit(caseId, 0, "New Name", 30, List.of()).andExpect(status().isOk());

        edit(caseId, 0, "Kofi Mensah", 30, List.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.edit").doesNotExist());
        assertThat(count("SELECT count(*) FROM case_edits WHERE case_id = ?", caseId)).isZero();
    }

    @Test
    void onlyTheReporterEditsAndOnlyAnotherModeratorDecides() throws Exception {
        String ownEmail = "own-moderator-" + UUID.randomUUID() + "@example.com";
        reporterId = user(ownEmail);
        jdbc.update("UPDATE users SET role = 'MODERATOR' WHERE id = ?", reporterId);
        String own = token(ownEmail);
        long caseId = insertCase("APPROVED");
        edit(caseId, 0, "New Name", 30, List.of()).andExpect(status().isNotFound());
        String stranger = reporter;
        reporter = own;
        edit(caseId, 0, "New Name", 30, List.of()).andExpect(status().isOk());

        decide(caseId, "approve", editId(caseId), 0, null, own).andExpect(status().isForbidden());
        decide(caseId, "approve", editId(caseId), 0, null, stranger).andExpect(status().isForbidden());
    }

    @Test
    void rejectedAndTakenDownCasesCannotBeEditedAndATakenDownEditCannotBeAccepted() throws Exception {
        edit(insertCase("REJECTED"), 0, "New Name", 30, List.of()).andExpect(status().isConflict());
        long caseId = insertCase("APPROVED");
        edit(caseId, 0, "New Name", 30, List.of()).andExpect(status().isOk());
        jdbc.update("""
                UPDATE cases SET review_status = 'TAKEN_DOWN', takedown_reason = 'x', taken_down_by = reporter_id,
                    taken_down_at = now() WHERE id = ?""", caseId);

        edit(caseId, 0, "Other Name", 30, List.of()).andExpect(status().isConflict());
        decide(caseId, "approve", editId(caseId), 0, null, moderator).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/admin/review/edits?size=50").header("Authorization", moderator))
                .andExpect(jsonPath("$.data.content[?(@.caseId == " + caseId + ")]").doesNotExist());
    }

    @Test
    void anotherPersonsUploadOrAnotherCasesPhotoCannotBeUsed() throws Exception {
        long caseId = insertCase("APPROVED");
        long foreign = photo(user("foreign-" + UUID.randomUUID() + "@example.com"), null);
        long elsewhere = photo(reporterId, insertCase("APPROVED"));
        long sixth = photo(reporterId, null);

        edit(caseId, 0, "New Name", 30, List.of(foreign)).andExpect(status().isNotFound());
        edit(caseId, 0, "New Name", 30, List.of(elsewhere)).andExpect(status().isConflict());
        edit(caseId, 0, "New Name", 30, List.of(sixth, sixth)).andExpect(status().isBadRequest());
        edit(caseId, 7, "New Name", 30, List.of()).andExpect(status().isConflict());
        assertThat(count("SELECT count(*) FROM case_edits WHERE case_id = ?", caseId)).isZero();
    }

    private ResultActions edit(long caseId, long version, String name, int age, List<Long> photos) throws Exception {
        return mvc.perform(put("/api/user/cases/{id}/details", caseId).header("Authorization", reporter)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"expectedCaseVersion":%d,"fullName":"%s","age":%d,"gender":"MALE",
                         "lastSeenDate":"2026-09-30","region":"GREATER_ACCRA","lastSeenLocation":"Madina",
                         "physicalDescription":"Slim","clothing":"Blue shirt","circumstances":"Did not return",
                         "publicContactNumber":"0200000000","photoFileIds":%s}""".formatted(version, name, age, photos)));
    }

    private ResultActions decide(long caseId, String decision, long editId, long version, String note, String token)
            throws Exception {
        return mvc.perform(post("/api/v1/admin/review/cases/{c}/edits/{e}/" + decision, caseId, editId)
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedEditVersion\":" + version
                        + (note == null ? "}" : ",\"note\":\"" + note + "\"}")));
    }

    private ResultActions publicCase(long caseId) throws Exception {
        return mvc.perform(get("/api/public/cases/{id}", caseId)).andExpect(status().isOk());
    }

    private long insertCase(String review) {
        boolean live = review.equals("APPROVED");
        return jdbc.queryForObject("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status, case_status,
                    approved_at, submitted_at, version)
                VALUES (?, 'Kofi Mensah', 30, 'MALE', DATE '2026-09-30', 'GREATER_ACCRA', 'Madina', 'Slim',
                    'Blue shirt', 'Did not return', '0200000000', ?, ?, CASE WHEN ? THEN now() END, now(), 0)
                RETURNING id
                """, Long.class, reporterId, review, live ? "MISSING" : null, live);
    }

    private long photo(long owner, Long caseId) {
        return jdbc.queryForObject("""
                INSERT INTO case_files (case_id, attached_at, uploaded_by, purpose, visibility, storage_key,
                    content_type, size_bytes, checksum_sha256)
                VALUES (?, CASE WHEN ? THEN now() END, ?, 'PHOTO', 'PUBLIC', ?, 'image/jpeg', 20, ?) RETURNING id
                """, Long.class, caseId, caseId != null, owner, "photos/" + UUID.randomUUID(), "a".repeat(64));
    }

    private String moderatorToken() {
        String email = "moderator-" + UUID.randomUUID() + "@example.com";
        jdbc.update("UPDATE users SET role = 'MODERATOR' WHERE id = ?", user(email));
        return token(email);
    }

    private String token(String email) {
        return "Bearer " + jwt.generateToken(users.loadUserByUsername(email));
    }

    private long editId(long caseId) {
        return jdbc.queryForObject("SELECT id FROM case_edits WHERE case_id = ? AND status = 'PENDING'", Long.class,
                caseId);
    }

    private long version(long caseId) {
        return jdbc.queryForObject("SELECT version FROM cases WHERE id = ?", Long.class, caseId);
    }

    private boolean deleted(long fileId) {
        return jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM case_files WHERE id = ?", Boolean.class, fileId);
    }

    private int notified(String type) {
        return count("SELECT count(*) FROM notifications WHERE type = '" + type + "' AND recipient_id = ?", reporterId);
    }

    private int audits(long caseId, String action) {
        return count("SELECT count(*) FROM audit_events WHERE target_type = 'CASE' AND action = '" + action
                + "' AND target_id = ?", caseId);
    }

    private int count(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }
}
