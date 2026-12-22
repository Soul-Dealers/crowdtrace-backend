package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class PublicSightingsEndpointTest extends CasePostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private CaseRecordRepository cases;
    @Autowired private Clock clock;

    private long familyId;
    private long senderId;
    private long liveCase;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        familyId = user(UUID.randomUUID() + "@example.com");
        senderId = user(UUID.randomUUID() + "@example.com");
        liveCase = approvedCase(CaseStatus.MISSING);
        today = LocalDate.now(clock.withZone(ZoneId.of("Africa/Accra")));
    }

    @Test
    void onlyCredibleSightingsAreCountedAndListed() throws Exception {
        sighting(liveCase, "CREDIBLE", today, "Madina", "Secret stall 4");
        sighting(liveCase, "UNCHECKED", today, null, "Unchecked spot");
        sighting(liveCase, "NOT_CREDIBLE", today, null, "Fake spot");

        String body = mvc.perform(get(path(liveCase))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.last14Days.length()").value(14))
                .andExpect(jsonPath("$.data.last14Days[13].count").value(1))
                .andExpect(jsonPath("$.data.recent.length()").value(1))
                .andExpect(jsonPath("$.data.recent[0].seenOn").value(today.toString()))
                .andExpect(jsonPath("$.data.recent[0].publicArea").value("Madina"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Secret stall", "Unchecked spot", "Fake spot", "Saw him", "details");
    }

    @Test
    void hiddenAreasListDatesOnly() throws Exception {
        sighting(liveCase, "CREDIBLE", today, "Madina", "Secret");
        jdbc.update("INSERT INTO case_sighting_settings (case_id, areas_hidden) VALUES (?, true)", liveCase);

        mvc.perform(get(path(liveCase))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recent.length()").value(1))
                .andExpect(jsonPath("$.data.recent[0].seenOn").value(today.toString()))
                .andExpect(jsonPath("$.data.recent[0].publicArea").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Madina"))));
    }

    @Test
    void aResolvedCaseShowsNothing() throws Exception {
        long resolved = approvedCase(CaseStatus.FOUND_SAFE);
        sighting(resolved, "CREDIBLE", today, "Madina", "Secret");

        mvc.perform(get(path(resolved))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.last14Days.length()").value(14))
                .andExpect(jsonPath("$.data.last14Days[?(@.count != 0)]").isEmpty())
                .andExpect(jsonPath("$.data.recent").isEmpty());
    }

    @Test
    void aCaseThatIsNotPublicIs404() throws Exception {
        long pending = cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.SUBMITTED).build()).getId();
        mvc.perform(get(path(pending))).andExpect(status().isNotFound());
        mvc.perform(get(path(Long.MAX_VALUE))).andExpect(status().isNotFound());
    }

    @Test
    void aTakenDownCaseIs404() throws Exception {
        long takenDown = cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.TAKEN_DOWN)
                .caseStatus(CaseStatus.MISSING).approvedAt(at(9)).takedownReason("Test").takenDownBy(familyId)
                .takenDownAt(at(11)).build()).getId();
        sighting(takenDown, "CREDIBLE", today, "Madina", "Secret");
        mvc.perform(get(path(takenDown))).andExpect(status().isNotFound());
    }

    @Test
    void fourteenDaysEndingTodayIncludingZeros() throws Exception {
        sighting(liveCase, "CREDIBLE", today.minusDays(13), "A", "x");
        sighting(liveCase, "CREDIBLE", today.minusDays(3), "B", "x");
        sighting(liveCase, "CREDIBLE", today.minusDays(3), "C", "x");
        sighting(liveCase, "CREDIBLE", today.minusDays(14), "Too old to count", "x");

        mvc.perform(get(path(liveCase))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.last14Days.length()").value(14))
                .andExpect(jsonPath("$.data.last14Days[0].date").value(today.minusDays(13).toString()))
                .andExpect(jsonPath("$.data.last14Days[0].count").value(1))
                .andExpect(jsonPath("$.data.last14Days[10].count").value(2))
                .andExpect(jsonPath("$.data.last14Days[13].date").value(today.toString()))
                .andExpect(jsonPath("$.data.last14Days[13].count").value(0))
                .andExpect(jsonPath("$.data.last14Days[5].count").value(0))
                // the list uses the same window: the sighting from 14 days ago is counted nowhere and not listed
                .andExpect(jsonPath("$.data.recent.length()").value(3))
                .andExpect(jsonPath("$.data.recent[2].publicArea").value("A"))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Too old to count"))));
    }

    @Test
    void theListHoldsAtMostTen() throws Exception {
        for (int i = 0; i < 12; i++) {
            sighting(liveCase, "CREDIBLE", today.minusDays(i % 3), "Area " + i, "x");
        }
        mvc.perform(get(path(liveCase))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recent.length()").value(10));
    }

    private static String path(long caseId) { return "/api/public/cases/" + caseId + "/sightings"; }

    private long approvedCase(CaseStatus status) {
        return cases.saveAndFlush(aCase(familyId).reviewStatus(ReviewStatus.APPROVED).caseStatus(status)
                .approvedAt(at(9))
                .resolvedAt(status == CaseStatus.MISSING ? null : at(12)).build()).getId();
    }

    private void sighting(long caseId, String verdict, LocalDate seenOn, String publicArea, String area) {
        jdbc.update("""
                INSERT INTO sightings (case_id, submitted_by, seen_on, region, area, details, verdict, public_area,
                                       created_at)
                VALUES (?, ?, ?, 'GREATER_ACCRA', ?, 'Saw him', ?, ?, now())
                """, caseId, senderId, seenOn, area, verdict, "CREDIBLE".equals(verdict) ? publicArea : null);
    }
}
