package com.souldealers.crowdtracebackend.modules.community;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseSensitiveDataPurgedEvent;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@org.springframework.test.context.TestPropertySource(properties = "rate-limit.enabled=true")
class SightingSubmitEndpointTest extends CasePostgresTestSupport {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final LocalDate LAST_SEEN = LocalDate.of(2026, 9, 30);

    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private CaseRecordRepository cases;
    @Autowired private CaseFileRepository files;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager txManager;

    private String senderEmail;
    private long senderId;
    private long liveCase;

    @BeforeEach
    void setUp() {
        senderEmail = UUID.randomUUID() + "@example.com";
        senderId = user(senderEmail);
        liveCase = approvedCase(CaseStatus.MISSING, ReviewStatus.APPROVED);
    }

    @Test
    void aSignedInUserSendsASightingAndSeesItAsReceived() throws Exception {
        send(liveCase, request(LAST_SEEN.plusDays(1), "  Madina market  ", "Saw him buying water", List.of()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.state").value("RECEIVED"))
                .andExpect(jsonPath("$.data.area").value("Madina market"))
                .andExpect(jsonPath("$.data.verdict").doesNotExist());

        mvc.perform(as(get(path(liveCase) + "/mine"), senderEmail)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].state").value("RECEIVED"));
        // someone else sees none of it
        String other = UUID.randomUUID() + "@example.com";
        user(other);
        mvc.perform(as(get(path(liveCase) + "/mine"), other)).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void photosAreAttachedAndLinkedInOrder() throws Exception {
        long a = photo(senderId), b = photo(senderId), c = photo(senderId);
        send(liveCase, request(LAST_SEEN, "Madina", "Details", List.of(c, a, b))).andExpect(status().isCreated());

        assertThat(jdbc.queryForList("SELECT file_id FROM sighting_photos ORDER BY position", Long.class))
                .containsExactly(c, a, b);
        assertThat(jdbc.queryForList("SELECT position FROM sighting_photos ORDER BY position", Integer.class))
                .containsExactly(0, 1, 2);
        assertThat(files.findAllById(List.of(a, b, c))).extracting(CaseFile::getCaseId).containsOnly(liveCase);
    }

    @Test
    void rejectsMoreThanThreePhotos() throws Exception {
        List<Long> ids = List.of(photo(senderId), photo(senderId), photo(senderId), photo(senderId));
        send(liveCase, request(LAST_SEEN, "Madina", "Details", ids)).andExpect(status().isBadRequest());
        assertThat(sightings()).isZero();
    }

    @Test
    void rejectsSeenOnBeforeLastSeenOrAfterToday() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Accra"));
        send(liveCase, request(LAST_SEEN.minusDays(1), "Madina", "Details", null)).andExpect(status().isBadRequest());
        send(liveCase, request(today.plusDays(1), "Madina", "Details", null)).andExpect(status().isBadRequest());
        send(liveCase, request(today, "Madina", "Details", null)).andExpect(status().isCreated());
        assertThat(sightings()).isEqualTo(1);
    }

    @Test
    void aNullPhotoIdIs400() throws Exception {
        send(liveCase, request(LAST_SEEN, "Madina", "Details", java.util.Arrays.asList(photo(senderId), null)))
                .andExpect(status().isBadRequest());
        assertThat(sightings()).isZero();
    }

    @Test
    void rejectsBlankOrOverlongAreaAndDetails() throws Exception {
        send(liveCase, request(LAST_SEEN, "   ", "Details", null)).andExpect(status().isBadRequest());
        send(liveCase, request(LAST_SEEN, "a".repeat(81), "Details", null)).andExpect(status().isBadRequest());
        send(liveCase, request(LAST_SEEN, "Madina", "  ", null)).andExpect(status().isBadRequest());
        send(liveCase, request(LAST_SEEN, "Madina", "d".repeat(1001), null)).andExpect(status().isBadRequest());
        send(liveCase, request(LAST_SEEN, " ".repeat(5) + "a".repeat(80) + " ", "Details", null))
                .andExpect(status().isCreated());
        assertThat(sightings()).isEqualTo(1);
    }

    @Test
    void refusesAClosedOrTakenDownCase() throws Exception {
        long safe = approvedCase(CaseStatus.FOUND_SAFE, ReviewStatus.APPROVED);
        long takenDown = approvedCase(CaseStatus.MISSING, ReviewStatus.TAKEN_DOWN);
        long pending = approvedCase(CaseStatus.MISSING, ReviewStatus.SUBMITTED);
        send(safe, request(LAST_SEEN, "Madina", "Details", null)).andExpect(status().isConflict());
        send(takenDown, request(LAST_SEEN, "Madina", "Details", null)).andExpect(status().isNotFound());
        send(pending, request(LAST_SEEN, "Madina", "Details", null)).andExpect(status().isNotFound());
        send(Long.MAX_VALUE, request(LAST_SEEN, "Madina", "Details", null)).andExpect(status().isNotFound());
        assertThat(sightings()).isZero();
    }

    @Test
    void guestsAreRefused() throws Exception {
        mvc.perform(post(path(liveCase)).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(request(LAST_SEEN, "Madina", "Details", null))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path(liveCase) + "/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    void theEleventhSightingInAnHourIsLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            send(liveCase, request(LAST_SEEN, "Madina", "Details " + i, null)).andExpect(status().isCreated());
        }
        send(liveCase, request(LAST_SEEN, "Madina", "One too many", null)).andExpect(status().isTooManyRequests());
        assertThat(sightings()).isEqualTo(10);
    }

    @Test
    void anInvalidSightingDoesNotUseUpTheAllowance() throws Exception {
        for (int i = 0; i < 12; i++) {
            send(liveCase, request(LAST_SEEN, " ", "Details", null)).andExpect(status().isBadRequest());
        }
        send(liveCase, request(LAST_SEEN, "Madina", "Details", null)).andExpect(status().isCreated());
    }

    @Test
    void purgeEventDeletesTheCasesSightingsAndSettings() throws Exception {
        long other = approvedCase(CaseStatus.MISSING, ReviewStatus.APPROVED);
        long a = photo(senderId);
        send(liveCase, request(LAST_SEEN, "Madina", "Details", List.of(a))).andExpect(status().isCreated());
        send(other, request(LAST_SEEN, "Osu", "Details", null)).andExpect(status().isCreated());
        jdbc.update("INSERT INTO case_sighting_settings (case_id, areas_hidden) VALUES (?, true)", liveCase);
        jdbc.update("INSERT INTO case_sighting_settings (case_id, areas_hidden) VALUES (?, true)", other);

        new TransactionTemplate(txManager).executeWithoutResult(
                tx -> events.publishEvent(new CaseSensitiveDataPurgedEvent(liveCase)));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sightings WHERE case_id = ?", Long.class, liveCase)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sighting_photos", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM case_sighting_settings WHERE case_id = ?", Long.class,
                liveCase)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sightings WHERE case_id = ?", Long.class, other)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM case_sighting_settings WHERE case_id = ?", Long.class,
                other)).isOne();
    }

    private static String path(long caseId) { return "/api/user/cases/" + caseId + "/sightings"; }

    private ResultActions send(long caseId, SubmitSightingRequest request) throws Exception {
        return mvc.perform(as(post(path(caseId)), senderEmail).content(JSON.writeValueAsString(request)));
    }

    private static SubmitSightingRequest request(LocalDate seenOn, String area, String details, List<Long> photos) {
        return new SubmitSightingRequest(seenOn, GhanaRegion.GREATER_ACCRA, area, details, photos);
    }

    private long sightings() { return jdbc.queryForObject("SELECT count(*) FROM sightings", Long.class); }

    private long photo(long uploader) {
        CaseFilePurpose purpose = CaseFilePurpose.SIGHTING_PHOTO;
        return files.saveAndFlush(CaseFile.builder().uploadedBy(uploader).purpose(purpose)
                .visibility(purpose.visibility()).storageKey(purpose.storagePrefix() + "/" + UUID.randomUUID())
                .contentType("image/jpeg").sizeBytes(10).checksumSha256("a".repeat(64)).build()).getId();
    }

    private long approvedCase(CaseStatus status, ReviewStatus review) {
        var builder = aCase(senderId).reviewStatus(review).caseStatus(status).approvedAt(at(9));
        if (status == CaseStatus.FOUND_SAFE) {
            builder.resolvedAt(at(10));
        }
        if (review == ReviewStatus.SUBMITTED) {
            builder.approvedAt(null).caseStatus(null);
        }
        if (review == ReviewStatus.TAKEN_DOWN) {
            builder.takedownReason("Hoax").takenDownBy(senderId).takenDownAt(at(10));
        }
        return cases.saveAndFlush(builder.build()).getId();
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        return request.header("Authorization", "Bearer " + jwt.generateToken(
                new SecurityUser(users.findByEmail(email).orElseThrow()))).contentType(MediaType.APPLICATION_JSON);
    }
}
