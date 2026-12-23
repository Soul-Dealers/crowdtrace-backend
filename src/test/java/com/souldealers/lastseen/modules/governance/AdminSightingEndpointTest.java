package com.souldealers.lastseen.modules.governance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.souldealers.lastseen.modules.casefile.CaseFilePurpose;
import com.souldealers.lastseen.modules.casefile.CaseStatus;
import com.souldealers.lastseen.modules.casefile.FileVisibility;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseFile;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.casefile.internal.storage.SignedFileAccess;
import com.souldealers.lastseen.modules.casefile.internal.storage.StoredObject;
import com.souldealers.lastseen.modules.identity.SecurityUser;
import com.souldealers.lastseen.modules.identity.internal.repository.UserRepository;
import com.souldealers.lastseen.shared.JwtService;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs without a test transaction so the after-commit notifier fires; every test uses its own cases. */
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(AdminSightingEndpointTest.Fixtures.class)
class AdminSightingEndpointTest extends CasePostgresTestSupport {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private CaseRecordRepository cases;
    @Autowired private CaseFileRepository files;

    private String familyEmail;
    private String senderEmail;
    private String moderatorEmail;
    private long familyId;
    private long senderId;
    private long liveCase;

    @BeforeEach
    void setUp() {
        familyEmail = UUID.randomUUID() + "@example.com";
        senderEmail = UUID.randomUUID() + "@example.com";
        moderatorEmail = UUID.randomUUID() + "@example.com";
        familyId = user(familyEmail);
        senderId = user(senderEmail);
        jdbc.update("INSERT INTO users (email, password_hash, display_name, role, account_status) "
                + "VALUES (?, 'x', 'Mod', 'MODERATOR', 'ACTIVE')", moderatorEmail);
        liveCase = approvedCase(CaseStatus.MISSING);
    }

    @Test
    void queueListsUncheckedSightingsOnOpenCasesOldestFirst() throws Exception {
        long frozenCase = approvedCase(CaseStatus.FOUND_SAFE);
        long second = sighting(liveCase, "Osu", "UNCHECKED", "2026-10-02 10:00:00");
        long first = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long checked = sighting(liveCase, "Tema", "NOT_CREDIBLE", "2026-10-01 09:00:00");
        long frozen = sighting(frozenCase, "Labone", "UNCHECKED", "2026-10-01 08:00:00");

        String body = mvc.perform(as(get("/api/v1/admin/sightings?size=50"), moderatorEmail))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body, "$.data.content[*].id");
        List<Long> mine = ids.stream().map(Number::longValue)
                .filter(i -> List.of(first, second, checked, frozen).contains(i)).toList();
        assertThat(mine).containsExactly(first, second);
        mvc.perform(as(get("/api/v1/admin/sightings?size=50"), moderatorEmail))
                .andExpect(jsonPath("$.data.content[?(@.id == " + first + ")].caseFullName").value("Kofi Mensah"))
                .andExpect(jsonPath("$.data.content[0].submittedBy").doesNotExist());
    }

    @Test
    void aTakenDownCaseIsLeftOutOfTheQueue() throws Exception {
        long takenDown = takenDownCase();
        long hidden = sighting(takenDown, "Labone", "UNCHECKED", "2026-10-01 08:00:00");
        long shown = sighting(liveCase, "Osu", "UNCHECKED", "2026-10-01 09:00:00");

        String body = mvc.perform(as(get("/api/v1/admin/sightings?size=50"), moderatorEmail))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body, "$.data.content[*].id");
        assertThat(ids.stream().map(Number::longValue)).contains(shown).doesNotContain(hidden);
    }

    @Test
    void queuePagesWithTheCursor() throws Exception {
        jdbc.update("DELETE FROM sightings");
        long a = sighting(liveCase, "A", "UNCHECKED", "2026-10-01 10:00:00");
        long b = sighting(liveCase, "B", "UNCHECKED", "2026-10-01 11:00:00");
        long c = sighting(liveCase, "C", "UNCHECKED", "2026-10-01 12:00:00");

        String page1 = mvc.perform(as(get("/api/v1/admin/sightings?size=2"), moderatorEmail))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value(a))
                .andExpect(jsonPath("$.data.content[1].id").value(b))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andReturn().getResponse().getContentAsString();
        String cursor = com.jayway.jsonpath.JsonPath.read(page1, "$.data.nextCursor");
        mvc.perform(as(get("/api/v1/admin/sightings?size=2&cursor=" + cursor), moderatorEmail))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(c))
                .andExpect(jsonPath("$.data.hasNext").value(false));
        mvc.perform(as(get("/api/v1/admin/sightings?size=0"), moderatorEmail)).andExpect(status().isBadRequest());
        mvc.perform(as(get("/api/v1/admin/sightings?size=51"), moderatorEmail)).andExpect(status().isBadRequest());
    }

    @Test
    void queueSkipsFrozenSightingsToFillThePage() throws Exception {
        jdbc.update("DELETE FROM sightings");
        long frozenCase = approvedCase(CaseStatus.FOUND_SAFE);
        sighting(frozenCase, "F1", "UNCHECKED", "2026-10-01 08:00:00");
        sighting(frozenCase, "F2", "UNCHECKED", "2026-10-01 08:30:00");
        long open = sighting(liveCase, "Open", "UNCHECKED", "2026-10-01 09:00:00");

        mvc.perform(as(get("/api/v1/admin/sightings?size=1"), moderatorEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(open))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    void queueScanIsBoundedAndTheCursorResumesAfterTheLastScannedRow() throws Exception {
        jdbc.update("DELETE FROM sightings");
        long frozenCase = approvedCase(CaseStatus.FOUND_SAFE);
        // size 1 reads 2 rows per batch; 5 batches cover 10 rows, so 12 frozen rows outlast one request.
        for (int i = 0; i < 12; i++) {
            sighting(frozenCase, "F" + i, "UNCHECKED", "2026-10-01 08:" + String.format("%02d", i) + ":00");
        }
        long open = sighting(liveCase, "Open", "UNCHECKED", "2026-10-01 09:00:00");
        long openLater = sighting(liveCase, "Later", "UNCHECKED", "2026-10-01 10:00:00");

        List<Long> seen = new java.util.ArrayList<>();
        String cursor = null;
        int requests = 0;
        boolean first = true;
        do {
            String body = mvc.perform(as(get("/api/v1/admin/sightings?size=1"
                    + (cursor == null ? "" : "&cursor=" + cursor)), moderatorEmail)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<Number> ids = com.jayway.jsonpath.JsonPath.read(body, "$.data.content[*].id");
            if (first) {
                assertThat(ids).isEmpty();
                assertThat((Boolean) com.jayway.jsonpath.JsonPath.read(body, "$.data.hasNext")).isTrue();
                first = false;
            }
            ids.forEach(i -> seen.add(i.longValue()));
            boolean hasNext = com.jayway.jsonpath.JsonPath.read(body, "$.data.hasNext");
            cursor = hasNext ? com.jayway.jsonpath.JsonPath.read(body, "$.data.nextCursor") : null;
            requests++;
        } while (cursor != null && requests < 20);

        assertThat(seen).containsExactly(open, openLater);
        assertThat(requests).isGreaterThan(1);
    }

    @Test
    void aModeratorMarksFromTheQueue() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");

        mark(moderatorEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value("CREDIBLE"));
        assertThat(jdbc.queryForObject("SELECT checked_by FROM sightings WHERE id = ?", Long.class, sighting))
                .isNotEqualTo(familyId);
        assertThat(audits("SIGHTING.MARKED", sighting)).isOne();
        mvc.perform(as(get("/api/v1/admin/cases/" + liveCase + "/sightings"), moderatorEmail))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(sighting));
        mvc.perform(as(get("/api/v1/admin/sightings?size=50"), moderatorEmail))
                .andExpect(jsonPath("$.data.content[?(@.id == " + sighting + ")]").isEmpty());
    }

    @Test
    void moderatorsReadAndChangeTheSettings() throws Exception {
        mvc.perform(as(get("/api/v1/admin/cases/" + liveCase + "/sighting-settings"), moderatorEmail))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.areasHidden").value(false));
        mvc.perform(as(put("/api/v1/admin/cases/" + liveCase + "/sighting-settings"), moderatorEmail)
                .content(JSON.writeValueAsString(Map.of("areasHidden", true)))).andExpect(status().isNoContent());
        mvc.perform(as(get("/api/v1/admin/cases/" + liveCase + "/sighting-settings"), moderatorEmail))
                .andExpect(jsonPath("$.data.areasHidden").value(true));
    }

    @Test
    void registeredUsersGet403() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long photo = photo(sighting);
        String base = "/api/v1/admin/cases/" + liveCase;
        for (String email : List.of(familyEmail, senderEmail)) {
            mvc.perform(as(get("/api/v1/admin/sightings"), email)).andExpect(status().isForbidden());
            mvc.perform(as(get(base + "/sightings"), email)).andExpect(status().isForbidden());
            mvc.perform(as(get(base + "/sighting-settings"), email)).andExpect(status().isForbidden());
            mvc.perform(as(put(base + "/sighting-settings"), email).content("{\"areasHidden\":true}"))
                    .andExpect(status().isForbidden());
            mvc.perform(as(put(base + "/sightings/" + sighting + "/verdict"), email)
                    .content("{\"verdict\":\"NOT_CREDIBLE\"}")).andExpect(status().isForbidden());
            mvc.perform(as(get(base + "/sightings/" + sighting + "/photos/" + photo + "/url"), email))
                    .andExpect(status().isForbidden());
        }
        assertThat(verdictOf(sighting)).isEqualTo("UNCHECKED");
    }

    @Test
    void aNewSightingNotifiesTheFamily() throws Exception {
        mvc.perform(as(post("/api/user/cases/" + liveCase + "/sightings"), senderEmail).content(JSON.writeValueAsString(
                Map.of("seenOn", "2026-10-05", "region", "GREATER_ACCRA", "area", "Madina", "details", "Saw him"))))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForList("SELECT recipient_id FROM notifications WHERE type = 'NEW_SIGHTING' "
                + "AND case_id = ?", Long.class, liveCase)).containsExactly(familyId);
        assertThat(jdbc.queryForObject("SELECT comment_id FROM notifications WHERE type = 'NEW_SIGHTING' "
                + "AND case_id = ?", Long.class, liveCase)).isNull();
    }

    @Test
    void moderatorOverridingTheFamilyNotifiesThem() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isOk());
        assertThat(notifications("SIGHTING_VERDICT_CHANGED")).isZero();

        mark(moderatorEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT recipient_id FROM notifications WHERE type = "
                + "'SIGHTING_VERDICT_CHANGED' AND case_id = ?", Long.class, liveCase)).containsExactly(familyId);
    }

    @Test
    void sameVerdictFromModeratorDoesNotNotifyFamily() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isOk());

        mark(moderatorEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isOk());

        assertThat(notifications("SIGHTING_VERDICT_CHANGED")).isZero();
        assertThat(audits("SIGHTING.MARKED", sighting)).isEqualTo(2);
    }

    @Test
    void moderatorMarkingAnUncheckedSightingDoesNotNotifyTheFamily() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(moderatorEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());
        assertThat(notifications("SIGHTING_VERDICT_CHANGED")).isZero();
    }

    @Test
    void familyOverridingAModeratorSendsNothing() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(moderatorEmail, sighting, "NOT_CREDIBLE", null).andExpect(status().isOk());

        mark(familyEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());

        assertThat(notifications("SIGHTING_VERDICT_CHANGED")).isZero();
    }

    @Test
    void theSenderSeesTheResultAndTheReasonAndIsToldOnEachChange() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mine().andExpect(jsonPath("$.data.sightings.content[0].sighting.state").value("RECEIVED"))
                .andExpect(jsonPath("$.data.sightings.content[0].caseId").value(liveCase))
                .andExpect(jsonPath("$.data.helped").value(0));

        markWithReason(sighting, "SOMEONE_ELSE").andExpect(status().isOk());
        mine().andExpect(jsonPath("$.data.sightings.content[0].sighting.state").value("NOT_A_MATCH"))
                .andExpect(jsonPath("$.data.sightings.content[0].sighting.reason").value("SOMEONE_ELSE"));
        assertThat(recipients("SIGHTING_CHECKED")).containsExactly(senderId);

        // The same mark again is no news; a different reason is.
        markWithReason(sighting, "SOMEONE_ELSE").andExpect(status().isOk());
        assertThat(recipients("SIGHTING_CHECKED")).hasSize(1);
        markWithReason(sighting, "ALREADY_REPORTED").andExpect(status().isOk());
        assertThat(recipients("SIGHTING_CHECKED")).hasSize(2);

        mark(moderatorEmail, sighting, "CREDIBLE", "Secret spot").andExpect(status().isOk());
        String body = mine().andExpect(jsonPath("$.data.sightings.content[0].sighting.state").value("HELPED"))
                .andExpect(jsonPath("$.data.sightings.content[0].sighting.reason").doesNotExist())
                .andExpect(jsonPath("$.data.helped").value(1)).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Secret spot");
        assertThat(recipients("SIGHTING_CHECKED")).containsExactly(senderId, senderId, senderId);
    }

    @Test
    void whileAreasAreHiddenNothingGivesTheResultAway() throws Exception {
        jdbc.update("INSERT INTO case_sighting_settings (case_id, areas_hidden) VALUES (?, true)", liveCase);
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        markWithReason(sighting, "SOMEONE_ELSE").andExpect(status().isOk());
        mark(moderatorEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk());

        mine().andExpect(jsonPath("$.data.sightings.content[0].sighting.state").value("CHECKED"))
                .andExpect(jsonPath("$.data.sightings.content[0].sighting.reason").doesNotExist())
                .andExpect(jsonPath("$.data.helped").value(0));
        mvc.perform(as(get("/api/user/cases/" + liveCase + "/sightings/mine"), senderEmail))
                .andExpect(jsonPath("$.data[0].state").value("CHECKED"));
        assertThat(recipients("SIGHTING_CHECKED")).containsExactly(senderId);
    }

    @Test
    void ownSightingsPageThroughNewestFirstAndSkipTakenDownCases() throws Exception {
        sighting(liveCase, "Oldest", "UNCHECKED", "2026-10-01 10:00:00");
        sighting(takenDownCase(), "Gone", "UNCHECKED", "2026-10-02 10:00:00");
        sighting(liveCase, "Newest", "UNCHECKED", "2026-10-03 10:00:00");

        String first = mvc.perform(as(get("/api/user/sightings?size=2"), senderEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sightings.content.length()").value(1))
                .andExpect(jsonPath("$.data.sightings.content[0].sighting.area").value("Newest"))
                .andExpect(jsonPath("$.data.sightings.hasNext").value(true)).andReturn().getResponse()
                .getContentAsString();
        String cursor = JSON.readTree(first).at("/data/sightings/nextCursor").asText();
        mvc.perform(as(get("/api/user/sightings").param("size", "2").param("cursor", cursor), senderEmail))
                .andExpect(jsonPath("$.data.sightings.content[0].sighting.area").value("Oldest"))
                .andExpect(jsonPath("$.data.sightings.hasNext").value(false));
        mvc.perform(as(get("/api/user/sightings?size=51"), senderEmail)).andExpect(status().isBadRequest());
        mvc.perform(as(get("/api/user/sightings"), familyEmail))
                .andExpect(jsonPath("$.data.sightings.content.length()").value(0));
    }

    @Test
    void onlyModeratorsSeeTheSendersTrackRecord() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        mark(familyEmail, sighting, "CREDIBLE", "Madina").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.senderRecord").doesNotExist());

        mvc.perform(as(get("/api/v1/admin/cases/" + liveCase + "/sightings"), moderatorEmail))
                .andExpect(jsonPath("$.data[0].senderRecord.helped").value(1))
                .andExpect(jsonPath("$.data[0].senderRecord.memberSince").isNotEmpty());
        mvc.perform(as(get("/api/user/cases/" + liveCase + "/sightings"), familyEmail))
                .andExpect(jsonPath("$.data[0].senderRecord").doesNotExist());
    }

    private ResultActions mine() throws Exception {
        return mvc.perform(as(get("/api/user/sightings"), senderEmail)).andExpect(status().isOk());
    }

    private ResultActions markWithReason(long sightingId, String reason) throws Exception {
        return mvc.perform(as(put("/api/user/cases/" + liveCase + "/sightings/" + sightingId + "/verdict"), familyEmail)
                .content(JSON.writeValueAsString(Map.of("verdict", "NOT_CREDIBLE", "reason", reason))));
    }

    private java.util.List<Long> recipients(String type) {
        return jdbc.queryForList("SELECT recipient_id FROM notifications WHERE type = ? AND case_id = ?", Long.class,
                type, liveCase);
    }

    @Test
    void adminPhotoAccessIsAudited() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long photo = photo(sighting);

        mvc.perform(as(get("/api/v1/admin/cases/" + liveCase + "/sightings/" + sighting + "/photos/" + photo + "/url"),
                moderatorEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("https://signed.test/sighting"))
                .andExpect(header().string("Cache-Control", "no-store"));

        assertThat(audits("CASE_FILE.PRIVATE_ACCESS_GRANTED", photo)).isOne();
    }

    @Test
    void adminPhotoRouteServesOnlyThatSightingsPhotos() throws Exception {
        long sighting = sighting(liveCase, "Madina", "UNCHECKED", "2026-10-01 10:00:00");
        long other = sighting(liveCase, "Osu", "UNCHECKED", "2026-10-01 11:00:00");
        long othersPhoto = photo(other);
        long publicPhoto = file(CaseFilePurpose.PHOTO);
        String base = "/api/v1/admin/cases/" + liveCase + "/sightings/";

        mvc.perform(as(get(base + sighting + "/photos/" + othersPhoto + "/url"), moderatorEmail))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(base + sighting + "/photos/" + publicPhoto + "/url"), moderatorEmail))
                .andExpect(status().isNotFound());
        assertThat(audits("CASE_FILE.PRIVATE_ACCESS_GRANTED", othersPhoto)).isZero();
        assertThat(audits("CASE_FILE.PRIVATE_ACCESS_GRANTED", publicPhoto)).isZero();
    }

    private long notifications(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = ? AND case_id = ?", Long.class,
                type, liveCase);
    }

    private ResultActions mark(String email, long sightingId, String verdict, String publicArea) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("verdict", verdict);
        body.put("publicArea", publicArea);
        String prefix = email.equals(familyEmail) ? "/api/user/cases/" : "/api/v1/admin/cases/";
        String path = prefix + liveCase + "/sightings/" + sightingId + "/verdict";
        return mvc.perform(as(put(path), email).content(JSON.writeValueAsString(body)));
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

    private long photo(long sightingId) {
        long fileId = file(CaseFilePurpose.SIGHTING_PHOTO);
        jdbc.update("INSERT INTO sighting_photos (sighting_id, file_id, position) VALUES (?, ?, 0)", sightingId,
                fileId);
        return fileId;
    }

    private long file(CaseFilePurpose purpose) {
        CaseFile saved = files.saveAndFlush(CaseFile.builder().uploadedBy(senderId).purpose(purpose)
                .visibility(purpose.visibility()).storageKey(purpose.storagePrefix() + "/" + UUID.randomUUID())
                .contentType("image/jpeg").sizeBytes(10).checksumSha256("a".repeat(64)).build());
        saved.attachTo(liveCase, LocalDateTime.now());
        return files.saveAndFlush(saved).getId();
    }

    private long approvedCase(CaseStatus status) {
        return cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.APPROVED).caseStatus(status)
                .approvedAt(at(9)).resolvedAt(status == CaseStatus.MISSING ? null : at(10)).build()).getId();
    }

    private long takenDownCase() {
        return cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.TAKEN_DOWN).caseStatus(CaseStatus.MISSING)
                .approvedAt(at(9)).takedownReason("Test").takenDownBy(familyId).takenDownAt(at(11)).build()).getId();
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        return request.header("Authorization", "Bearer " + jwt.generateToken(
                new SecurityUser(users.findByEmail(email).orElseThrow()))).contentType(MediaType.APPLICATION_JSON);
    }

    static class Fixtures {
        @Bean SignedFileAccess adminSightingTestSigner() {
            return (StoredObject object, Duration ttl, boolean inline) -> URI.create(
                    "https://signed.test/" + (object.visibility() == FileVisibility.PRIVATE ? "sighting" : "photo"));
        }
    }
}
