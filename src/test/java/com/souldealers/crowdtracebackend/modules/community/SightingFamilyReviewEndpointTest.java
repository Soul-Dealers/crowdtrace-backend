package com.souldealers.crowdtracebackend.modules.community;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.FileVisibility;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.SignedFileAccess;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.StoredObject;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Import(SightingFamilyReviewEndpointTest.Fixtures.class)
class SightingFamilyReviewEndpointTest extends CasePostgresTestSupport {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private CaseRecordRepository cases;
    @Autowired private CaseFileRepository files;
    @Autowired private SightingReviewService reviewService;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private String familyEmail;
    private String senderEmail;
    private String strangerEmail;
    private long familyId;
    private long senderId;
    private long liveCase;

    @BeforeEach
    void setUp() {
        familyEmail = UUID.randomUUID() + "@example.com";
        senderEmail = UUID.randomUUID() + "@example.com";
        strangerEmail = UUID.randomUUID() + "@example.com";
        familyId = user(familyEmail);
        senderId = user(senderEmail);
        user(strangerEmail);
        liveCase = approvedCase(CaseStatus.MISSING);
    }

    @Test
    void theFamilySeesAllSightingsOnTheirCaseWithDetailsAndPhotos() throws Exception {
        long photo = photo();
        long older = sighting(liveCase, "Madina market", "UNCHECKED", "2026-10-01 10:00:00");
        long checked = sighting(liveCase, "Osu", "NOT_CREDIBLE", "2026-10-03 10:00:00");
        long newest = sighting(liveCase, "Tema", "UNCHECKED", "2026-10-02 10:00:00");
        link(newest, photo, 0);

        mvc.perform(as(get(path(liveCase)), familyEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].id").value(newest))
                .andExpect(jsonPath("$.data[0].area").value("Tema"))
                .andExpect(jsonPath("$.data[0].details").value("Saw him"))
                .andExpect(jsonPath("$.data[0].region").value("GREATER_ACCRA"))
                .andExpect(jsonPath("$.data[0].verdict").value("UNCHECKED"))
                .andExpect(jsonPath("$.data[0].photoFileIds[0]").value(photo))
                .andExpect(jsonPath("$.data[1].id").value(older))
                .andExpect(jsonPath("$.data[2].id").value(checked))
                .andExpect(jsonPath("$.data[0].submittedBy").doesNotExist())
                .andExpect(jsonPath("$.data[0].submitter").doesNotExist());
    }

    @Test
    void strangersAndTheSenderGet404() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long photo = photo();
        link(sighting, photo, 0);
        String verdict = JSON.writeValueAsString(Map.of("verdict", "NOT_CREDIBLE"));
        String settings = JSON.writeValueAsString(Map.of("areasHidden", true));

        for (String email : List.of(strangerEmail, senderEmail)) {
            mvc.perform(as(get(path(liveCase)), email)).andExpect(status().isNotFound());
            mvc.perform(as(put(path(liveCase) + "/" + sighting + "/verdict"), email).content(verdict))
                    .andExpect(status().isNotFound());
            mvc.perform(as(put("/api/user/cases/" + liveCase + "/sighting-settings"), email).content(settings))
                    .andExpect(status().isNotFound());
            mvc.perform(as(get("/api/user/cases/" + liveCase + "/sighting-settings"), email))
                    .andExpect(status().isNotFound());
            mvc.perform(as(get(path(liveCase) + "/" + sighting + "/photos/" + photo + "/url"), email))
                    .andExpect(status().isNotFound());
        }
        assertThat(verdictOf(sighting)).isEqualTo("UNCHECKED");
        assertThat(audits("SIGHTING.MARKED", sighting)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM case_sighting_settings", Long.class)).isZero();
    }

    @Test
    void markingCredibleSetsThePublicAreaAndAuditsIt() throws Exception {
        long sighting = sighting(liveCase, "Madina market stall 4", "UNCHECKED", "2026-10-01 10:00:00");

        mark(familyEmail, sighting, "CREDIBLE", "  Madina  ").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value("CREDIBLE"))
                .andExpect(jsonPath("$.data.publicArea").value("Madina"))
                .andExpect(jsonPath("$.data.checkedAt").exists());

        assertThat(audits("SIGHTING.MARKED", sighting)).isOne();
        assertThat(jdbc.queryForObject("SELECT metadata::text FROM audit_events WHERE action = 'SIGHTING.MARKED'",
                String.class)).contains("\"verdict\": \"CREDIBLE\"").contains("\"caseId\": " + liveCase)
                .doesNotContain("Madina");
        assertThat(jdbc.queryForObject("SELECT actor_id FROM audit_events WHERE action = 'SIGHTING.MARKED'",
                Long.class)).isEqualTo(familyId);
        assertThat(jdbc.queryForObject("SELECT checked_by FROM sightings WHERE id = ?", Long.class, sighting))
                .isEqualTo(familyId);
    }

    @Test
    void credibleWithoutPublicAreaIs400() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "CREDIBLE", null).andExpect(status().isBadRequest());
        mark(familyEmail, sighting, "CREDIBLE", "   ").andExpect(status().isBadRequest());
        mark(familyEmail, sighting, "CREDIBLE", "a".repeat(61)).andExpect(status().isBadRequest());
        mark(familyEmail, sighting, "CREDIBLE", "a".repeat(60)).andExpect(status().isOk());
        assertThat(audits("SIGHTING.MARKED", sighting)).isOne();
    }

    @Test
    void uncheckedVerdictIs400() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "UNCHECKED", null).andExpect(status().isBadRequest());
        mvc.perform(as(put(path(liveCase) + "/" + sighting + "/verdict"), familyEmail).content("{}"))
                .andExpect(status().isBadRequest());
        assertThat(verdictOf(sighting)).isEqualTo("UNCHECKED");
        assertThat(audits("SIGHTING.MARKED", sighting)).isZero();
    }

    @Test
    void notCredibleClearsPublicArea() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());
        mark(familyEmail, sighting, "NOT_CREDIBLE", "Ignored").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value("NOT_CREDIBLE"))
                .andExpect(jsonPath("$.data.publicArea").doesNotExist());
        assertThat(jdbc.queryForObject("SELECT public_area FROM sightings WHERE id = ?", String.class, sighting))
                .isNull();
    }

    @Test
    void remarkingReplacesTheVerdictAndAuditsAgain() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isOk());
        mark(familyEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());

        assertThat(audits("SIGHTING.MARKED", sighting)).isEqualTo(2);
        assertThat(verdictOf(sighting)).isEqualTo("CREDIBLE");
    }

    @Test
    void markingAnUnknownSightingOrAnotherCasesSightingIs404() throws Exception {
        long otherCase = approvedCase(CaseStatus.MISSING);
        long elsewhere = sighting(otherCase, "Osu", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, elsewhere, "NOT_CREDIBLE", null).andExpect(status().isNotFound());
        mark(familyEmail, Long.MAX_VALUE, "NOT_CREDIBLE", null).andExpect(status().isNotFound());
        assertThat(verdictOf(elsewhere)).isEqualTo("UNCHECKED");
    }

    @Test
    void markingAFrozenCaseIsRefused() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        jdbc.update("UPDATE cases SET case_status = 'FOUND_SAFE', resolved_at = now() WHERE id = ?", liveCase);
        entityManager.clear(); // the test transaction still holds the case as it was loaded

        mark(familyEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isConflict());
        mvc.perform(as(put("/api/user/cases/" + liveCase + "/sighting-settings"), familyEmail)
                .content(JSON.writeValueAsString(Map.of("areasHidden", true)))).andExpect(status().isConflict());

        assertThat(verdictOf(sighting)).isEqualTo("UNCHECKED");
        assertThat(audits("SIGHTING.MARKED", sighting)).isZero();
        mvc.perform(as(get(path(liveCase)), familyEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void aTakenDownCaseStaysReadableButCannotBeMarked() throws Exception {
        long takenDown = takenDownCase();
        long sighting = sighting(takenDown, "Madina", "UNCHECKED", "2026-10-01 10:00:00");

        mvc.perform(as(get(path(takenDown)), familyEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(sighting));
        mark(takenDown, familyEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isConflict());
        assertThat(verdictOf(sighting)).isEqualTo("UNCHECKED");
    }

    @Test
    void hidingAreasIsAuditedAndReadBack() throws Exception {
        assertThat(reviewService.areasHidden(liveCase)).isFalse();
        mvc.perform(as(get("/api/user/cases/" + liveCase + "/sighting-settings"), familyEmail))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.areasHidden").value(false));

        mvc.perform(as(put("/api/user/cases/" + liveCase + "/sighting-settings"), familyEmail)
                .content(JSON.writeValueAsString(Map.of("areasHidden", true)))).andExpect(status().isNoContent());
        assertThat(reviewService.areasHidden(liveCase)).isTrue();
        mvc.perform(as(get("/api/user/cases/" + liveCase + "/sighting-settings"), familyEmail))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.areasHidden").value(true));
        mvc.perform(as(put("/api/user/cases/" + liveCase + "/sighting-settings"), familyEmail)
                .content(JSON.writeValueAsString(Map.of("areasHidden", false)))).andExpect(status().isNoContent());
        assertThat(reviewService.areasHidden(liveCase)).isFalse();

        assertThat(jdbc.queryForList("SELECT metadata::text FROM audit_events WHERE action = 'SIGHTING.AREAS_SET' "
                + "AND target_type = 'CASE' AND target_id = ? ORDER BY id", String.class, liveCase))
                .hasSize(2).first().asString().contains("\"areasHidden\": true");
    }

    @Test
    void photoRedirectServesOnlyThatSightingsPhotos() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long other = sighting(liveCase, "Osu", "UNCHECKED", "2026-10-01 11:00:00");
        long photo = photo(), othersPhoto = photo(), publicPhoto = publicPhoto();
        link(sighting, photo, 0);
        link(other, othersPhoto, 0);

        mvc.perform(as(get(path(liveCase) + "/" + sighting + "/photos/" + photo + "/url"), familyEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("https://signed.test/sighting"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(as(get(path(liveCase) + "/" + sighting + "/photos/" + othersPhoto + "/url"), familyEmail))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(path(liveCase) + "/" + sighting + "/photos/" + publicPhoto + "/url"), familyEmail))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(path(liveCase) + "/" + other + "/photos/" + photo + "/url"), familyEmail))
                .andExpect(status().isNotFound());
    }

    private static String path(long caseId) { return "/api/user/cases/" + caseId + "/sightings"; }

    private ResultActions mark(String email, long sightingId, String verdict, String publicArea) throws Exception {
        return mark(liveCase, email, sightingId, verdict, publicArea);
    }

    private ResultActions mark(long caseId, String email, long sightingId, String verdict, String publicArea)
            throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("verdict", verdict);
        body.put("publicArea", publicArea);
        return mvc.perform(as(put(path(caseId) + "/" + sightingId + "/verdict"), email)
                .content(JSON.writeValueAsString(body)));
    }

    private String verdictOf(long sightingId) {
        return jdbc.queryForObject("SELECT verdict FROM sightings WHERE id = ?", String.class, sightingId);
    }

    private long audits(String action, long targetId) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE action = ? AND target_id = ?",
                Long.class, action, targetId);
    }

    private long sighting(long caseId, String area, String verdict, String createdAt) {
        String publicArea = verdict.equals("CREDIBLE") ? "Somewhere" : null;
        return jdbc.queryForObject("""
                INSERT INTO sightings (case_id, submitted_by, seen_on, region, area, details, verdict, public_area,
                                       created_at)
                VALUES (?, ?, '2026-10-05', 'GREATER_ACCRA', ?, 'Saw him', ?, ?, ?::timestamp) RETURNING id
                """, Long.class, caseId, senderId, area, verdict, publicArea, createdAt);
    }

    private void link(long sightingId, long fileId, int position) {
        jdbc.update("INSERT INTO sighting_photos (sighting_id, file_id, position) VALUES (?, ?, ?)", sightingId,
                fileId, position);
    }

    private long photo() { return file(CaseFilePurpose.SIGHTING_PHOTO); }

    private long publicPhoto() { return file(CaseFilePurpose.PHOTO); }

    private long file(CaseFilePurpose purpose) {
        CaseFile saved = files.saveAndFlush(CaseFile.builder().uploadedBy(senderId).purpose(purpose)
                .visibility(purpose.visibility()).storageKey(purpose.storagePrefix() + "/" + UUID.randomUUID())
                .contentType("image/jpeg").sizeBytes(10).checksumSha256("a".repeat(64)).build());
        saved.attachTo(liveCase, java.time.LocalDateTime.now());
        return files.saveAndFlush(saved).getId();
    }

    private long approvedCase(CaseStatus status) {
        return cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.APPROVED).caseStatus(status)
                .approvedAt(at(9)).build()).getId();
    }

    private long takenDownCase() {
        return cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.TAKEN_DOWN).caseStatus(CaseStatus.MISSING)
                .approvedAt(at(9)).takedownReason("Test").takenDownBy(familyId).takenDownAt(at(11)).build()).getId();
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        return request.header("Authorization", "Bearer " + jwt.generateToken(
                new SecurityUser(users.findByEmail(email).orElseThrow()))).contentType(MediaType.APPLICATION_JSON);
    }

    /** The test context has no real storage signer; this one stands in so the signed-link path is covered. */
    static class Fixtures {
        @Bean SignedFileAccess sightingTestSigner() {
            return (StoredObject object, Duration ttl, boolean inline) -> URI.create(
                    "https://signed.test/" + (object.visibility() == FileVisibility.PRIVATE ? "sighting" : "photo"));
        }
    }
}
