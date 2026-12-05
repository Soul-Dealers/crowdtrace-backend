package com.souldealers.crowdtracebackend.modules.operations;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.identity.SecurityUser;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import com.souldealers.crowdtracebackend.shared.JwtService;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSeed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Import(AnalyticsEndpointTest.StatementCounting.class)
class AnalyticsEndpointTest extends CasePostgresTestSupport {
    private static final String URL = "/api/v1/admin/analytics/overview";
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 15, 0, 0);
    static final AtomicInteger STATEMENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired JsonMapper json;
    AnalyticsSeed seed;
    String moderator;

    @BeforeEach
    void prepare() {
        seed = new AnalyticsSeed(jdbc);
        moderator = token("MODERATOR");
    }

    private String token(String role) {
        String email = "analytics-" + role.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        seed.user(email, role);
        return "Bearer " + jwt.generateToken(new SecurityUser(users.findByEmail(email).orElseThrow()));
    }

    private static MockHttpServletRequestBuilder overview(LocalDateTime from, LocalDateTime to) {
        return get(URL).param("from", from.toString()).param("to", to.toString());
    }

    private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
        String body = mvc.perform(request.header("Authorization", moderator)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data");
    }

    @Test
    void onlyModeratorsAndSuperAdminsCanRead() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", token("REGISTERED_USER"))).andExpect(status().isForbidden());
        mvc.perform(get(URL).header("Authorization", moderator)).andExpect(status().isOk());
        mvc.perform(get(URL).header("Authorization", token("SUPER_ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void defaultsToTheLast30DaysInDayBuckets() throws Exception {
        JsonNode data = read(get(URL));

        LocalDateTime from = LocalDateTime.parse(data.path("from").asString());
        LocalDateTime to = LocalDateTime.parse(data.path("to").asString());
        assertThat(Duration.between(from, to)).isEqualTo(Duration.ofDays(30));
        assertThat(to).isEqualTo(LocalDateTime.parse(data.path("generatedAt").asString()));
        assertThat(data.path("bucket").asString()).isEqualTo("DAY");
        assertThat(data.path("series").size()).isBetween(30, 31);
    }

    @Test
    void emptyPlatformGivesZerosAndNulls() throws Exception {
        JsonNode data = read(overview(FROM, TO));

        assertThat(data.path("region").isNull()).isTrue();
        for (String counts : new String[] {"cases", "cases/now", "community", "notifications", "retention"}) {
            data.at("/" + counts).properties().forEach(field -> {
                if (field.getValue().isNumber()) {
                    assertThat(field.getValue().asLong()).as(field.getKey()).isZero();
                }
            });
        }
        assertThat(data.at("/cases/approvalRate").isNull()).isTrue();
        assertThat(data.at("/cases/medianReviewSeconds").isNull()).isTrue();
        assertThat(data.at("/cases/p90ReviewSeconds").isNull()).isTrue();
        assertThat(data.at("/community/reportsPer100Comments").isNull()).isTrue();
        assertThat(data.at("/community/medianModerationResponseSeconds").isNull()).isTrue();
        assertThat(data.at("/retention/lastRun").isNull()).isTrue();
        assertThat(data.path("series").size()).isEqualTo(14);
        data.path("series").forEach(point -> point.properties().forEach(field -> {
            if (!field.getKey().equals("start")) {
                assertThat(field.getValue().asLong()).as(field.getKey()).isZero();
            }
        }));
        assertThat(data.at("/series/0/start").asString()).isEqualTo("2026-10-01T00:00:00");
    }

    @Test
    void firstPointStartsAtFromNotTheBucketStart() throws Exception {
        LocalDateTime wednesday = LocalDateTime.of(2026, 10, 7, 9, 30);
        seed.submitted("VOLTA", LocalDateTime.of(2026, 10, 5, 12, 0));
        seed.submitted("VOLTA", LocalDateTime.of(2026, 10, 7, 9, 0));
        seed.submitted("VOLTA", LocalDateTime.of(2026, 10, 8, 12, 0));
        seed.submitted("VOLTA", LocalDateTime.of(2026, 10, 12, 12, 0));

        JsonNode data = read(overview(wednesday, wednesday.plusDays(40)));

        assertThat(data.path("bucket").asString()).isEqualTo("WEEK");
        assertThat(data.at("/series/0/start").asString()).isEqualTo("2026-10-07T09:30:00");
        assertThat(data.at("/series/0/submitted").asLong()).isEqualTo(1);
        assertThat(data.at("/series/1/start").asString()).isEqualTo("2026-10-12T00:00:00");
        assertThat(data.at("/series/1/submitted").asLong()).isEqualTo(1);
        assertThat(data.at("/cases/submitted").asLong()).isEqualTo(2);
    }

    @Test
    void rejectsBadRanges() throws Exception {
        for (MockHttpServletRequestBuilder bad : new MockHttpServletRequestBuilder[] {
                overview(FROM, FROM), overview(TO, FROM), overview(FROM, FROM.plusDays(733)),
                overview(FROM, TO).param("region", "ATLANTIS")}) {
            mvc.perform(bad.header("Authorization", moderator)).andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        }
        JsonNode future = read(overview(LocalDateTime.now().minusDays(2), LocalDateTime.now().plusDays(5)));
        assertThat(future.path("series").size()).isGreaterThanOrEqualTo(7);
    }

    @Test
    void ratesAndDurationsAreComputed() throws Exception {
        for (int i = 0; i < 3; i++) {
            long caseId = seed.approved("VOLTA", FROM.plusDays(1), FROM.plusDays(1).plusHours(2));
            seed.review(caseId, "APPROVED", FROM.plusDays(1).plusHours(2));
        }
        long rejected = seed.caseRow("VOLTA", "REJECTED", null, FROM.plusDays(1), null);
        seed.review(rejected, "REJECTED", FROM.plusDays(1).plusHours(2));
        long live = seed.approved("VOLTA", FROM.minusDays(10), FROM.minusDays(10));
        for (int i = 0; i < 4; i++) {
            seed.comment(live, FROM.plusDays(2), null);
        }
        seed.report(seed.comment(live, FROM.minusDays(1), null), FROM.plusDays(2), FROM.plusDays(2).plusHours(3));

        JsonNode data = read(overview(FROM, TO));

        assertThat(data.at("/cases/approvalRate").asDouble()).isEqualTo(0.75);
        assertThat(data.at("/cases/medianReviewSeconds").asLong()).isEqualTo(7200);
        assertThat(data.at("/community/reportsPer100Comments").asDouble()).isEqualTo(25.0);
        assertThat(data.at("/community/medianModerationResponseSeconds").asLong()).isEqualTo(10800);
        assertThat(data.at("/community/reportsResolved").asLong()).isEqualTo(1);
    }

    @Test
    void regionNarrowsCaseLinkedMetricsOnly() throws Exception {
        long volta = seed.approved("VOLTA", FROM.plusDays(1), FROM.plusDays(1));
        long ashanti = seed.approved("ASHANTI", FROM.plusDays(1), FROM.plusDays(1));
        seed.comment(volta, FROM.plusDays(2), null);
        seed.comment(ashanti, FROM.plusDays(2), null);
        seed.statusEmail(FROM.plusDays(2));
        seed.retentionRun("DELETE", FROM.plusDays(3), "SUCCEEDED", 1, 0, 0, 0);

        JsonNode all = read(overview(FROM, TO));
        JsonNode inVolta = read(overview(FROM, TO).param("region", "VOLTA"));

        assertThat(inVolta.path("region").asString()).isEqualTo("VOLTA");
        assertThat(all.at("/cases/submitted").asLong()).isEqualTo(2);
        assertThat(inVolta.at("/cases/submitted").asLong()).isEqualTo(1);
        assertThat(inVolta.at("/community/comments").asLong()).isEqualTo(1);
        assertThat(inVolta.at("/notifications/statusEmailsSent").asLong()).isEqualTo(1);
        assertThat(inVolta.path("retention")).isEqualTo(all.path("retention"));
        assertThat(inVolta.at("/retention/runs").asLong()).isEqualTo(1);
    }

    @Test
    void payloadCarriesNoIdentityOrText() throws Exception {
        String reporterEmail = "zz-marker-reporter-" + UUID.randomUUID() + "@example.com";
        long reporter = seed.user(reporterEmail, "REGISTERED_USER");
        long caseId = seed.caseRow("VOLTA", "APPROVED", "MISSING", FROM.plusDays(1), FROM.plusDays(1),
                "ZZ-MARKER-name", "ZZ-MARKER-description", "ZZ-MARKER-circumstances");
        jdbc.update("UPDATE cases SET reporter_id = ? WHERE id = ?", reporter, caseId);
        jdbc.update("""
                INSERT INTO case_sensitive_details (case_id, reporter_relationship, medical_conditions,
                    known_associates, vehicle_info, social_media_handles)
                VALUES (?, 'ZZ-MARKER-rel', 'ZZ-MARKER-med', 'ZZ-MARKER-assoc', 'ZZ-MARKER-car', 'ZZ-MARKER-handle')
                """, caseId);
        jdbc.update("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, attached_at)
                VALUES (?, ?, 'REPORT', 'PRIVATE', 'ZZ-MARKER-key', 'application/pdf', 1, repeat('a', 64), ?)
                """, caseId, reporter, FROM.plusDays(1));
        seed.review(caseId, "APPROVED", FROM.plusDays(1), "ZZ-MARKER-review-notes");
        long comment = seed.comment(caseId, FROM.plusDays(2), null, "ZZ-MARKER-comment");
        seed.report(comment, FROM.plusDays(2), FROM.plusDays(3), "ZZ-MARKER-details", "ZZ-MARKER-resolution");
        seed.follow(caseId, FROM.plusDays(2));
        seed.notification(caseId, FROM.plusDays(2), null);
        seed.statusChanged(caseId, "MISSING", "FOUND_SAFE", FROM.plusDays(3));
        seed.retentionRun("DELETE", FROM.plusDays(3), "SUCCEEDED", 1, 0, 0, 0);

        String body = mvc.perform(overview(FROM, TO).header("Authorization", moderator)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContainIgnoringCase("zz-marker").doesNotContain(reporterEmail)
                .doesNotContain("\"" + caseId + "\"");
        Set<String> leaves = new TreeSet<>();
        collectLeaves(json.readTree(body).path("data"), "", leaves);
        assertThat(leaves).containsExactlyInAnyOrder(
                "bucket", "from", "generatedAt", "region", "to",
                "cases.submitted", "cases.approved", "cases.rejected", "cases.approvalRate",
                "cases.medianReviewSeconds", "cases.p90ReviewSeconds", "cases.resolved", "cases.takenDown",
                "cases.now.pendingReview", "cases.now.live", "cases.now.resolved", "cases.now.closed",
                "cases.now.takenDown", "cases.now.rejected",
                "community.comments", "community.reports", "community.reportsPer100Comments", "community.removed",
                "community.reportsResolved", "community.medianModerationResponseSeconds",
                "community.openReportsNow", "community.follows", "community.followsNow",
                "notifications.inApp", "notifications.inAppRead", "notifications.statusEmailsSent",
                "notifications.deliveriesFailed", "notifications.deliveriesPending",
                "retention.runs", "retention.succeeded", "retention.failed", "retention.casesCleaned",
                "retention.casesFailed", "retention.objectsDeleted", "retention.objectsFailed",
                "retention.lastRun.finishedAt", "retention.lastRun.outcome",
                "series[*].start", "series[*].submitted", "series[*].approved", "series[*].rejected",
                "series[*].resolved", "series[*].takenDown", "series[*].comments", "series[*].reports",
                "series[*].removed", "series[*].follows");
    }

    @Test
    void statementCountDoesNotGrowWithData() throws Exception {
        seedActivity(5);
        int few = statementsFor(overview(FROM, TO));
        seedActivity(200);
        int many = statementsFor(overview(FROM, TO));
        int manyInRegion = statementsFor(overview(FROM, TO).param("region", "VOLTA"));

        assertThat(few).isPositive();
        assertThat(many).isEqualTo(few);
        assertThat(manyInRegion).isEqualTo(few);
    }

    private void seedActivity(int cases) {
        for (int i = 0; i < cases; i++) {
            long caseId = seed.approved(i % 2 == 0 ? "VOLTA" : "ASHANTI", FROM.plusHours(i), FROM.plusHours(i + 1));
            seed.review(caseId, "APPROVED", FROM.plusHours(i + 1));
            seed.report(seed.comment(caseId, FROM.plusHours(i + 2), null), FROM.plusHours(i + 3), null);
            seed.follow(caseId, FROM.plusHours(i + 2));
        }
    }

    private int statementsFor(MockHttpServletRequestBuilder request) throws Exception {
        STATEMENTS.set(0);
        mvc.perform(request.header("Authorization", moderator)).andExpect(status().isOk());
        return STATEMENTS.get();
    }

    private static void collectLeaves(JsonNode node, String path, Set<String> leaves) {
        if (node.isObject()) {
            node.properties().forEach(e -> collectLeaves(e.getValue(),
                    path.isEmpty() ? e.getKey() : path + "." + e.getKey(), leaves));
        } else if (node.isArray()) {
            node.forEach(item -> collectLeaves(item, path + "[*]", leaves));
        } else {
            leaves.add(path);
        }
    }

    /** Counts statements prepared on any connection, so a request's statement count can be compared. */
    @TestConfiguration(proxyBeanMethods = false)
    static class StatementCounting {
        @Bean
        static BeanPostProcessor countStatements() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof DataSource dataSource)) return bean;
                    return Proxy.newProxyInstance(DataSource.class.getClassLoader(), new Class<?>[] {DataSource.class},
                            (proxy, method, args) -> {
                                Object result = invoke(dataSource, method, args);
                                return result instanceof Connection connection ? counting(connection) : result;
                            });
                }
            };
        }

        private static Connection counting(Connection connection) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        if (Set.of("prepareStatement", "createStatement", "prepareCall").contains(method.getName())) {
                            STATEMENTS.incrementAndGet();
                        }
                        return invoke(connection, method, args);
                    });
        }

        private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
