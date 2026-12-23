package com.souldealers.lastseen.modules.governance;

import com.jayway.jsonpath.JsonPath;
import com.souldealers.lastseen.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.lastseen.modules.casefile.internal.storage.SignedFileAccess;
import com.souldealers.lastseen.modules.casefile.internal.storage.StoredObject;
import com.souldealers.lastseen.modules.identity.EvidenceUploads;
import com.souldealers.lastseen.modules.identity.internal.repository.UserRepository;
import com.souldealers.lastseen.modules.identity.SecurityUser;
import com.souldealers.lastseen.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(VerificationEvidenceTest.Signing.class)
class VerificationEvidenceTest extends CasePostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;

    private String applicant;
    private long applicantId;
    private String moderator;

    @BeforeEach
    void accounts() {
        applicant = UUID.randomUUID() + "@example.com";
        applicantId = user(applicant);
        moderator = UUID.randomUUID() + "@example.com";
        jdbc.update("INSERT INTO users (email, password_hash, display_name, role, account_status) "
                + "VALUES (?, 'x', 'Mod', 'MODERATOR', 'ACTIVE')", moderator);
    }

    @Test
    void aModeratorOpensTheUploadedEvidenceAndEachViewIsAudited() throws Exception {
        String body = submit(EvidenceUploads.pdf(jdbc, applicantId)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.evidenceContentType").value("application/pdf"))
                .andExpect(jsonPath("$.data.evidenceReference").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        long requestId = JsonPath.<Number>read(body, "$.data.id").longValue();

        open(requestId, moderator).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("https://files.test/inline"));
        open(requestId, applicant).andExpect(status().isForbidden());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE action = "
                + "'VERIFICATION.EVIDENCE_VIEWED' AND target_id = ?", Long.class, requestId)).isEqualTo(1);
    }

    @Test
    void onlyTheApplicantsOwnEvidenceUploadIsAccepted() throws Exception {
        long someoneElses = EvidenceUploads.pdf(jdbc, user(UUID.randomUUID() + "@example.com"));
        submit(someoneElses).andExpect(status().isNotFound());

        long casePhoto = EvidenceUploads.pdf(jdbc, applicantId);
        jdbc.update("UPDATE case_files SET purpose = 'REPORT' WHERE id = ?", casePhoto);
        submit(casePhoto).andExpect(status().isBadRequest());
    }

    @Test
    void aRequestWithWrittenEvidenceHasNoFileToOpen() throws Exception {
        long requestId = jdbc.queryForObject("INSERT INTO verification_requests (user_id, verification_type, status, "
                + "evidence_reference) VALUES (?, 'NGO', 'PENDING', 'Registration 1234') RETURNING id", Long.class,
                applicantId);

        open(requestId, moderator).andExpect(status().isNotFound());
    }

    private ResultActions submit(long fileId) throws Exception {
        return mvc.perform(post("/api/v1/verification-requests").header("Authorization", bearer(applicant))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verificationType\":\"NGO\",\"evidenceFileId\":" + fileId + "}"));
    }

    private ResultActions open(long requestId, String email) throws Exception {
        return mvc.perform(get("/api/v1/admin/verification-requests/{id}/evidence/url", requestId)
                .param("inline", "true").header("Authorization", bearer(email)));
    }

    private String bearer(String email) {
        return "Bearer " + jwt.generateToken(new SecurityUser(users.findByEmail(email).orElseThrow()));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Signing {
        @Bean SignedFileAccess signedFileAccess() {
            return (StoredObject object, Duration ttl, boolean inline) ->
                    URI.create("https://files.test/" + (inline ? "inline" : "download"));
        }
    }
}
