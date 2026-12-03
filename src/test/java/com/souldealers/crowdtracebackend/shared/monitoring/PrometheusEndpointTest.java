package com.souldealers.crowdtracebackend.shared.monitoring;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PrometheusEndpointTest {
    static final String PATH = "/actuator/prometheus";
    /** Spellings that can reach the same endpoint; none may bypass the token (CT-038 review finding). */
    static final List<String> VARIANTS = List.of("/actuator/%70rometheus", "/actuator/prometheus/",
            "/actuator/prometheus;jsessionid=x", "/actuator//prometheus", "/actuator/./prometheus");

    static void assertNoMetricsWithoutToken(MockMvc mvc) throws Exception {
        for (String variant : VARIANTS) {
            int status = mvc.perform(get(URI.create(variant))).andReturn().getResponse().getStatus();
            assertThat(status).as(variant).isNotEqualTo(200);
        }
    }

    static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    @AutoConfigureMockMvc
    @TestPropertySource(properties = "crowdtrace.monitoring.scrape-token=s3cret-scrape-token")
    class WithToken extends CasePostgresTestSupport {
        @Autowired private MockMvc mvc;

        @Test
        void theScrapeTokenReadsMetrics() throws Exception {
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("prometheus", "s3cret-scrape-token")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("notification_deliveries_exhausted")));
        }

        @Autowired private DependencySampler sampler;

        @Test
        void requestLatencyHasHistogramBucketsForThePercentilePanel() throws Exception {
            mvc.perform(get("/api/public/cases")).andExpect(status().isOk());

            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("prometheus", "s3cret-scrape-token")))
                    .andExpect(content().string(containsString("http_server_requests_seconds_bucket{")));
        }

        @Test
        void sampledDatabaseHealthIsScraped() throws Exception {
            sampler.sample();

            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("prometheus", "s3cret-scrape-token")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("crowdtrace_dependency_up{dependency=\"db\"} 1.0")))
                    .andExpect(content().string(containsString("crowdtrace_monitoring_sampled_at ")));
        }

        @Test
        void missingOrWrongCredentialsAreUnauthorized() throws Exception {
            mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("prometheus", "wrong")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("admin", "s3cret-scrape-token")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer s3cret-scrape-token"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void theScrapeTokenIsNotALoginAnywhereElse() throws Exception {
            mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, basic("prometheus", "s3cret-scrape-token")))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void pathVariantsNeedTheTokenToo() throws Exception {
            assertNoMetricsWithoutToken(mvc);
        }

        @Test
        void publicHealthStillHidesDetails() throws Exception {
            mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @AutoConfigureMockMvc
    class WithoutToken extends CasePostgresTestSupport {
        @Autowired private MockMvc mvc;

        @Test
        void metricsAreNeverServed() throws Exception {
            // Without a configured token no credential is accepted (401; was 404 before the CT-038 review fix).
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, basic("prometheus", "")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
            assertNoMetricsWithoutToken(mvc);
        }
    }
}
