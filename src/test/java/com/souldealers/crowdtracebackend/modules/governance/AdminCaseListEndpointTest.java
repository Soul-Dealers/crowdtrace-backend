package com.souldealers.crowdtracebackend.modules.governance;

import com.jayway.jsonpath.JsonPath;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.UserRoles;
import com.souldealers.crowdtracebackend.shared.JwtService;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AdminCaseListEndpointTest extends ReviewDecisionTestSupport {
    private static final String BASE = "/api/v1/admin/cases";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    private String token(String email) {
        return "Bearer " + jwt.generateToken(new SecurityUser(users.findByEmail(email).orElseThrow()));
    }

    private String actorToken(UserRoles role) {
        String email = email(role.name().toLowerCase(Locale.ROOT));
        actor(email, role);
        return token(email);
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", token);
    }

    @Test
    void onlyModeratorsAndSuperAdminsCanList() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(as(get(BASE), actorToken(UserRoles.REGISTERED_USER))).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE), actorToken(UserRoles.MODERATOR))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray());
        mvc.perform(as(get(BASE), actorToken(UserRoles.SUPER_ADMIN))).andExpect(status().isOk());
    }

    @Test
    void reporterSearchIsSuperAdminOnly() throws Exception {
        mvc.perform(as(get(BASE).param("reporterEmail", "nobody@example.com"), actorToken(UserRoles.MODERATOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdminFindsOneReportersCasesWhateverTheEmailCase() throws Exception {
        String otherEmail = email("other-reporter");
        long other = actor(otherEmail, UserRoles.REGISTERED_USER);
        long first = pendingCaseWithReport(other).getId();
        long second = pendingCaseWithReport(other).getId();
        pendingCaseWithReport(reporter);

        String body = mvc.perform(as(get(BASE).param("reporterEmail", otherEmail.toUpperCase(Locale.ROOT)),
                        actorToken(UserRoles.SUPER_ADMIN)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<Integer> ids = JsonPath.read(body, "$.data.content[*].id");
        assertThat(ids).containsExactly((int) second, (int) first);
    }

    @Test
    void unknownReporterEmailGivesAnEmptyPage() throws Exception {
        mvc.perform(as(get(BASE).param("reporterEmail", "missing-" + System.nanoTime() + "@example.com"),
                        actorToken(UserRoles.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    void repeatedMultiValueParametersAllApply() throws Exception {
        String otherEmail = email("multi");
        long other = actor(otherEmail, UserRoles.REGISTERED_USER);
        long submitted = pendingCaseWithReport(other).getId();
        long underReview = pendingCaseWithReport(other).getId();
        jdbc.update("UPDATE cases SET review_status = 'UNDER_REVIEW' WHERE id = ?", underReview);
        jdbc.update("UPDATE cases SET review_status = 'REJECTED' WHERE id = ?", pendingCaseWithReport(other).getId());

        String body = mvc.perform(as(get(BASE).param("reporterEmail", otherEmail)
                        .param("reviewStatus", "SUBMITTED").param("reviewStatus", "UNDER_REVIEW"),
                        actorToken(UserRoles.SUPER_ADMIN)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<Integer> ids = JsonPath.read(body, "$.data.content[*].id");
        assertThat(ids).containsExactlyInAnyOrder((int) submitted, (int) underReview);
    }

    @Test
    void cursorFromAnotherSortIsRejected() throws Exception {
        pendingCaseWithReport(reporter);
        pendingCaseWithReport(reporter);
        String admin = actorToken(UserRoles.SUPER_ADMIN);
        String body = mvc.perform(as(get(BASE).param("reporterEmail", reporterEmail).param("size", "1"), admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(body, "$.data.nextCursor");

        mvc.perform(as(get(BASE).param("sort", "CLOSED").param("cursor", cursor), admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shortNameSearchAndBadParametersAreRejected() throws Exception {
        String moderator = actorToken(UserRoles.MODERATOR);
        mvc.perform(as(get(BASE).param("q", "ab"), moderator)).andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE).param("sort", "NAME"), moderator)).andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE).param("lastSeenFrom", "2026-13-01"), moderator)).andExpect(status().isBadRequest());
    }
}
