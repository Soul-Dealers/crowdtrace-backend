package com.souldealers.crowdtracebackend;

import com.souldealers.crowdtracebackend.RouteAuthorizationMatrixTest.Access;
import com.souldealers.crowdtracebackend.modules.identity.SecurityConfig;
import com.souldealers.crowdtracebackend.shared.ratelimit.RateLimit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Rules every operation in the published contract must follow, so the generated client knows who may call an
 * operation and which errors it can get. Roles come from {@link RouteAuthorizationMatrixTest#POLICY} (taken from the
 * product spec), public routes from {@link SecurityConfig#publicEndpoints}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "cors.allowed-origins=http://localhost")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OpenApiRulesTest {

    private static final Set<String> VERBS = Set.of("get", "post", "put", "patch", "delete");
    private static final Set<Access> ROLE_RESTRICTED = EnumSet.of(Access.REGISTERED, Access.MODERATOR, Access.SUPER_ADMIN);
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private static final AntPathMatcher PATHS = new AntPathMatcher();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private JsonNode spec;

    @BeforeAll
    void loadSpec() throws Exception {
        var response = mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse();
        assertThat(response.getStatus()).as("GET /v3/api-docs").isEqualTo(200);
        spec = JsonMapper.builder().build().readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(spec.path("paths").size()).as("documented paths").isGreaterThan(50);
    }

    @Test
    void everyOperationIsDescribedTaggedAndUniquelyIdentified() {
        Set<String> ids = new HashSet<>();
        Set<String> declaredTags = new HashSet<>();
        spec.path("tags").forEach(tag -> {
            if (!tag.path("description").asString("").isBlank()) declaredTags.add(tag.path("name").asString());
        });
        assertThat(violations((route, op) -> {
            List<String> found = new ArrayList<>();
            if (op.path("summary").asString("").isBlank()) found.add("summary");
            if (op.path("description").asString("").isBlank()) found.add("description");
            if (op.path("tags").isEmpty()) found.add("tags");
            op.path("tags").forEach(tag -> {
                if (!declaredTags.contains(tag.asString())) found.add("tag '" + tag.asString() + "' declared with a description");
            });
            if (!ids.add(op.path("operationId").asString(""))) found.add("unique operationId");
            return found;
        })).isEmpty();
    }

    @Test
    void securityAndAuthErrorsFollowTheRoutePolicy() {
        assertThat(violations((route, op) -> {
            List<String> found = new ArrayList<>();
            String path = route.substring(route.indexOf(' ') + 1);
            boolean isPublic = Arrays.stream(SecurityConfig.publicEndpoints).anyMatch(p -> PATHS.match(p, path));
            JsonNode security = op.get("security");
            if (isPublic) {
                if (security == null || !security.isEmpty()) found.add("security: [] (public)");
                return found;
            }
            if (security != null && security.isEmpty()) found.add("bearerAuth (protected route marked public)");
            Access access = RouteAuthorizationMatrixTest.POLICY.get(route);
            if (access == null) found.add("a RouteAuthorizationMatrixTest.POLICY entry");
            if (!op.path("responses").has("401")) found.add("401");
            if (ROLE_RESTRICTED.contains(access) && !op.path("responses").has("403")) found.add("403");
            return found;
        })).isEmpty();
    }

    @Test
    void rateLimitedOperationsDocumentTooManyRequestsWithRetryAfter() {
        Set<String> rateLimited = new HashSet<>();
        handlerMapping.getHandlerMethods().forEach((info, handler) -> {
            if (handler.hasMethodAnnotation(RateLimit.class)) {
                info.getPatternValues().forEach(path -> info.getMethodsCondition().getMethods()
                        .forEach(verb -> rateLimited.add(verb.name() + " " + path)));
            }
        });
        assertThat(rateLimited).isNotEmpty();
        assertThat(violations((route, op) -> rateLimited.contains(route)
                && !resolve(op.path("responses").path("429")).path("headers").has("Retry-After")
                ? List.of("429 with Retry-After") : List.of())).isEmpty();
    }

    @Test
    void operationsWithInputDocumentBadRequest() {
        assertThat(violations((route, op) -> {
            boolean hasInput = op.has("requestBody") || !op.path("parameters").isEmpty()
                    || !pathItem(route).path("parameters").isEmpty();
            return hasInput && !op.path("responses").has("400") ? List.of("400") : List.of();
        })).isEmpty();
    }

    @Test
    void everyApiErrorResponseIsProblemDetail() {
        assertThat(violations((route, op) -> {
            List<String> found = new ArrayList<>();
            // Actuator's health probes answer 503 with their own {status: DOWN} body.
            if (route.contains(" /actuator/")) {
                if (!"#/components/schemas/HealthResponse".equals(op.at("/responses/503/content/application~1json/schema/$ref").asString(""))) {
                    found.add("503 as application/json HealthResponse");
                }
                return found;
            }
            op.path("responses").properties().forEach(e -> {
                if (!e.getKey().matches("[45]\\d\\d")) return;
                JsonNode content = resolve(e.getValue()).path("content");
                if (content.size() != 1
                        || !PROBLEM.equals(content.path("application/problem+json").path("schema").path("$ref").asString(""))) {
                    found.add(e.getKey() + " as application/problem+json ProblemDetail");
                }
            });
            return found;
        })).isEmpty();
    }

    @Test
    void apiResponsesNameTheirRealContentType() {
        assertThat(violations((route, op) -> {
            List<String> found = new ArrayList<>();
            if (!route.contains(" /api/")) return found;
            op.path("responses").properties().forEach(e -> {
                if (resolve(e.getValue()).path("content").has("*/*")) found.add(e.getKey() + " without */*");
            });
            return found;
        })).isEmpty();
    }

    @Test
    void problemDetailRequiresWhatEveryErrorCarriesAndTypesFieldErrors() {
        JsonNode problem = spec.at("/components/schemas/ProblemDetail");
        List<String> required = new ArrayList<>();
        problem.path("required").forEach(n -> required.add(n.asString()));
        assertThat(required).containsExactlyInAnyOrder("type", "title", "status", "detail", "instance", "code",
                "correlationId");
        assertThat(problem.at("/properties/errors/additionalProperties/type").asString()).isEqualTo("array");
        assertThat(problem.at("/properties/errors/additionalProperties/items/type").asString()).isEqualTo("string");
    }

    /** Annotating only an error response drops springdoc's default 200. */
    @Test
    void everyOperationDocumentsItsSuccess() {
        assertThat(violations((route, op) -> {
            for (var status : op.path("responses").propertyNames()) {
                if (status.matches("[23]\\d\\d")) return List.of();
            }
            return List.of("a 2xx or 3xx response");
        })).isEmpty();
    }

    @Test
    void redirectsDocumentARequiredLocation() {
        assertThat(violations((route, op) -> {
            List<String> found = new ArrayList<>();
            op.path("responses").properties().forEach(e -> {
                JsonNode location = resolve(e.getValue()).path("headers").path("Location");
                if (e.getKey().startsWith("3") && !location.path("required").asBoolean(false)) {
                    found.add(e.getKey() + " with a required Location header");
                }
            });
            return found;
        })).isEmpty();
    }

    @Test
    void everyApiOperationDocumentsInternalError() {
        assertThat(violations((route, op) -> route.contains(" /api/") && !op.path("responses").has("500")
                ? List.of("500") : List.of())).isEmpty();
    }

    /** A body sent with a content type the operation doesn't read is answered 415 UNSUPPORTED_MEDIA_TYPE. */
    @Test
    void everyOperationWithABodyDocumentsUnsupportedMediaType() {
        assertThat(violations((route, op) -> route.contains(" /api/") && op.has("requestBody")
                && !op.path("responses").has("415") ? List.of("415") : List.of())).isEmpty();
    }

    /**
     * Timestamps are LocalDateTime written in UTC without an offset, which is not an RFC 3339 date-time. The one
     * Instant, a signed link's expiry, carries an offset.
     */
    @Test
    void timestampsAreDocumentedAsUtcWithoutOffset() {
        List<String> dateTimes = new ArrayList<>();
        List<JsonNode> local = new ArrayList<>();
        collectFormats(spec, "", dateTimes, local);
        assertThat(dateTimes).containsExactly("/components/schemas/SignedFileUrl/properties/expiresAt");
        assertThat(local).isNotEmpty().allSatisfy(schema -> {
            assertThat(schema.path("pattern").asString()).isNotBlank();
            assertThat(schema.path("description").asString()).contains("UTC");
        });
    }

    /** OpenAPI 3.1 has no nullable keyword: a field the code can leave null must list "null" among its types. */
    @Test
    void fieldsTheCodeLeavesNullAcceptNull() {
        JsonNode schemas = spec.path("components").path("schemas");
        assertThat(schemas.at("/AdminAuditEventResponse/properties/actorEmail/type").toString()).contains("null");
        assertThat(schemas.at("/AdminCaseListItem/properties/caseStatus/type").toString()).contains("null");
        assertThat(schemas.at("/AdminCaseListItem/properties/caseStatus/enum").toString()).contains("null");
        assertThat(schemas.at("/ContentReportView/properties/resolution/type").toString()).contains("null");
        assertThat(schemas.at("/CommentModerationQueueItem/properties/author/anyOf").toString())
                .contains("#/components/schemas/PublicUserResponse").contains("null");
        assertThat(schemas.at("/UserApiResponse/properties/errors/type").toString()).contains("null");
    }

    /**
     * Jackson writes every property, null or not, so a success body always carries all of them. Listing them as
     * required is what lets the breaking-change check report a removed field.
     */
    @Test
    void successBodiesRequireEveryProperty() {
        List<String> optional = new ArrayList<>();
        Set<JsonNode> seen = new HashSet<>();
        forEachOperation((route, op) -> {
            if (!route.contains(" /api/")) return;
            op.path("responses").properties().forEach(e -> {
                if (e.getKey().startsWith("2")) {
                    resolve(e.getValue()).path("content").values()
                            .forEach(media -> collectOptional(media.path("schema"), route, seen, optional));
                }
            });
        });
        assertThat(seen).hasSizeGreaterThan(50);
        assertThat(optional).isEmpty();
    }

    /** Requiring every property of a success body would wrongly tighten a request body sharing its schema. */
    @Test
    void requestBodiesAndSuccessBodiesShareNoSchema() {
        Set<String> requests = new HashSet<>();
        Set<String> successes = new HashSet<>();
        forEachOperation((route, op) -> {
            collectRefs(op.path("requestBody"), requests);
            op.path("responses").properties().forEach(e -> {
                if (e.getKey().startsWith("2")) collectRefs(resolve(e.getValue()), successes);
            });
        });
        assertThat(requests).isNotEmpty();
        requests.retainAll(successes);
        assertThat(requests).isEmpty();
    }

    private void collectRefs(JsonNode node, Set<String> refs) {
        if (node.isObject()) {
            if (node.has("$ref") && refs.add(node.get("$ref").asString())) collectRefs(resolve(node), refs);
            node.values().forEach(child -> collectRefs(child, refs));
        } else if (node.isArray()) {
            node.forEach(child -> collectRefs(child, refs));
        }
    }

    private void collectOptional(JsonNode schema, String at, Set<JsonNode> seen, List<String> optional) {
        JsonNode resolved = resolve(schema);
        if (!resolved.isObject() || !seen.add(resolved)) return;
        Set<String> required = new HashSet<>();
        resolved.path("required").forEach(n -> required.add(n.asString()));
        resolved.path("properties").properties().forEach(e -> {
            if (!required.contains(e.getKey())) optional.add(at + " " + e.getKey());
            collectOptional(e.getValue(), at + " " + e.getKey(), seen, optional);
        });
        collectOptional(resolved.path("items"), at + "[]", seen, optional);
        collectOptional(resolved.path("additionalProperties"), at + "{}", seen, optional);
        for (String group : List.of("anyOf", "oneOf", "allOf")) {
            resolved.path(group).forEach(member -> collectOptional(member, at, seen, optional));
        }
    }

    @Test
    void everyReferenceResolves() {
        List<String> broken = new ArrayList<>();
        collectBrokenRefs(spec, broken);
        assertThat(broken).isEmpty();
    }

    private List<String> violations(java.util.function.BiFunction<String, JsonNode, List<String>> rule) {
        List<String> all = new ArrayList<>();
        forEachOperation((route, op) -> rule.apply(route, op).forEach(missing -> all.add(route + " needs " + missing)));
        return all;
    }

    private void forEachOperation(BiConsumer<String, JsonNode> action) {
        spec.path("paths").properties().forEach(path -> path.getValue().properties().forEach(op -> {
            if (VERBS.contains(op.getKey())) action.accept(op.getKey().toUpperCase() + " " + path.getKey(), op.getValue());
        }));
    }

    private JsonNode pathItem(String route) {
        return spec.path("paths").path(route.substring(route.indexOf(' ') + 1));
    }

    private JsonNode resolve(JsonNode node) {
        return node.has("$ref") ? spec.at(node.get("$ref").asString().substring(1)) : node;
    }

    private static void collectFormats(JsonNode node, String at, List<String> dateTimes, List<JsonNode> local) {
        if (node.isObject()) {
            String format = node.path("format").isString() ? node.get("format").asString() : "";
            if (format.equals("date-time")) dateTimes.add(at);
            if (format.equals("local-date-time")) local.add(node);
        }
        if (node.isObject()) {
            node.properties().forEach(e -> collectFormats(e.getValue(), at + "/" + e.getKey(), dateTimes, local));
        }
        if (node.isArray()) node.forEach(child -> collectFormats(child, at + "/[]", dateTimes, local));
    }

    private void collectBrokenRefs(JsonNode node, List<String> broken) {
        if (node.isObject()) {
            JsonNode ref = node.get("$ref");
            if (ref != null && ref.isString() && (!ref.asString().startsWith("#/") || spec.at(ref.asString().substring(1)).isMissingNode())) {
                broken.add(ref.asString());
            }
            node.values().forEach(child -> collectBrokenRefs(child, broken));
        } else if (node.isArray()) {
            node.forEach(child -> collectBrokenRefs(child, broken));
        }
    }

}
