package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The home endpoint and the feature endpoints over HTTP; responses are checked against the OpenAPI document. */
@AutoConfigureMockMvc
class HomeFeatureEndpointTest extends CasePostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private CaseRecordRepository cases;

    private String superAdmin;
    private String moderator;
    private long caseId;

    @BeforeEach
    void setUp() {
        long reporter = user("home-endpoint-" + System.nanoTime() + "@example.com");
        superAdmin = staff("SUPER_ADMIN");
        moderator = staff("MODERATOR");
        caseId = cases.saveAndFlush(aCase(reporter).fullName("Abena Owusu").reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).lastSeenDate(LocalDate.of(2026, 11, 20)).submittedAt(at(1))
                .approvedAt(at(2)).build()).getId();
    }

    @Test
    void superAdminFeaturesACaseAndGuestsSeeItOnTheHomePageWithoutTheReason() throws Exception {
        mvc.perform(as(put("/api/v1/admin/cases/{id}/feature", caseId), superAdmin)
                        .content("{\"reason\":\"Family appeal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reason").value("Family appeal"));

        mvc.perform(get("/api/public/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.featured", hasSize(1)))
                .andExpect(jsonPath("$.data.featured[0].id").value(caseId))
                .andExpect(jsonPath("$.data.recentlyMissing", hasSize(0)))
                .andExpect(jsonPath("$.data.openCount").value(1))
                .andExpect(content().string(not(containsString("Family appeal"))));

        mvc.perform(as(delete("/api/v1/admin/cases/{id}/feature", caseId), superAdmin))
                .andExpect(status().isOk());
        mvc.perform(get("/api/public/home"))
                .andExpect(jsonPath("$.data.featured", hasSize(0)))
                .andExpect(jsonPath("$.data.recentlyMissing[0].id").value(caseId));
    }

    @Test
    void moderatorsAreRefusedAndBadRequestsAreProblems() throws Exception {
        mvc.perform(as(put("/api/v1/admin/cases/{id}/feature", caseId), moderator).content("{\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(as(put("/api/v1/admin/cases/{id}/feature", caseId), superAdmin).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(delete("/api/v1/admin/cases/{id}/feature", caseId), superAdmin))
                .andExpect(status().isConflict());
    }

    private String staff(String role) {
        String email = role.toLowerCase() + "-" + System.nanoTime() + "@example.com";
        jdbc.update("INSERT INTO users (email, password_hash, display_name, role, account_status) "
                + "VALUES (?, 'x', 'Staff', ?, 'ACTIVE')", email, role);
        return email;
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        return request.header("Authorization", "Bearer " + jwt.generateToken(
                new SecurityUser(users.findByEmail(email).orElseThrow()))).contentType(MediaType.APPLICATION_JSON);
    }
}
