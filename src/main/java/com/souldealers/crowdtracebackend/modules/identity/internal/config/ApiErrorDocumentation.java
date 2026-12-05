package com.souldealers.crowdtracebackend.modules.identity.internal.config;

import com.souldealers.crowdtracebackend.modules.identity.SecurityConfig;
import com.souldealers.crowdtracebackend.shared.ratelimit.RateLimit;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Documents the errors every operation can get from the shared security and validation layers, derived from the
 * code that produces them: public routes from {@link SecurityConfig#publicEndpoints}, 403 from the handler's method
 * security, 429 from {@link RateLimit}, 400 from any request input, 500 on every API operation. Responses an operation documents itself win.
 * API error responses declared with only a status and description get the ProblemDetail body. Also types
 * {@code ProblemDetail.errors}.
 */
@Component
class ApiErrorDocumentation implements OpenApiCustomizer {

    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private static final AntPathMatcher PATHS = new AntPathMatcher();

    private final ApplicationContext context;

    ApiErrorDocumentation(ApplicationContext context) {
        this.context = context;
    }

    @Override
    public void customise(OpenAPI openApi) {
        // Set here, after springdoc copies the OpenAPI bean: its plain-Jackson copy cannot read this schema.
        Schema<?> problem = openApi.getComponents().getSchemas().get("ProblemDetail");
        Schema<?> errors = problem.getProperties().get("errors");
        errors.setAdditionalProperties(new ArraySchema().items(new StringSchema()));
        Map<String, HandlerMethod> handlers = handlersByRoute();
        openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((verb, operation) -> {
            HandlerMethod handler = handlers.get(verb.name() + " " + path);
            if (operation.getResponses() == null) {
                operation.setResponses(new ApiResponses());
            }
            operation.getResponses().forEach((status, response) -> {
                // Springdoc fills a bare annotated error response with the method's return type under */*.
                if (path.startsWith("/api/") && status.matches("[45]\\d\\d") && response.get$ref() == null
                        && (response.getContent() == null
                        || !response.getContent().containsKey("application/problem+json"))) {
                    response.setContent(problem(response.getDescription()).getContent());
                }
                // Springdoc also lists successes under */*; the API only answers with JSON. A hand-written
                // application/json entry wins.
                Content content = response.getContent();
                if (path.startsWith("/api/") && content != null && content.containsKey("*/*")) {
                    MediaType any = content.remove("*/*");
                    content.putIfAbsent("application/json", any);
                }
            });
            if (isPublic(path)) {
                operation.setSecurity(List.of());
            } else {
                addIfMissing(operation, "401", "Authentication required: the bearer token is missing, invalid, "
                        + "expired or revoked (code UNAUTHORIZED).");
                if (handler != null && roleRestricted(handler)) {
                    addIfMissing(operation, "403", "The caller's role may not use this operation (code FORBIDDEN).");
                }
            }
            if (path.startsWith("/api/")) {
                addIfMissing(operation, "500", "Unexpected server error; quote correlationId when reporting it "
                        + "(code INTERNAL_ERROR).");
            }
            if (path.startsWith("/api/") && operation.getRequestBody() != null) {
                addIfMissing(operation, "415", "The body's content type is not one this operation reads "
                        + "(code UNSUPPORTED_MEDIA_TYPE).");
            }
            if (hasInput(item, operation)) {
                addIfMissing(operation, "400", "A parameter or body field is missing, malformed or out of range "
                        + "(codes VALIDATION_FAILED, INVALID_REQUEST or MALFORMED_REQUEST).");
            }
            if (handler != null && handler.hasMethodAnnotation(RateLimit.class)
                    && !operation.getResponses().containsKey("429")) {
                operation.getResponses().addApiResponse("429", problem("Too many requests from this client; retry "
                        + "after Retry-After seconds (code RATE_LIMIT_EXCEEDED).")
                        .addHeaderObject("Retry-After", new Header()
                                .description("Seconds until the request may be retried.")
                                .schema(new IntegerSchema().format("int64").minimum(BigDecimal.ONE))));
            }
        }));
    }

    private Map<String, HandlerMethod> handlersByRoute() {
        Map<String, HandlerMethod> handlers = new HashMap<>();
        context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class).getHandlerMethods()
                .forEach((info, handler) -> info.getPatternValues().forEach(pattern -> info.getMethodsCondition()
                        .getMethods().forEach(method -> handlers.put(method.name() + " " + pattern, handler))));
        return handlers;
    }

    private static boolean isPublic(String path) {
        return Arrays.stream(SecurityConfig.publicEndpoints).anyMatch(pattern -> PATHS.match(pattern, path));
    }

    private static boolean roleRestricted(HandlerMethod handler) {
        PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), PreAuthorize.class);
        if (rule == null) {
            rule = AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), PreAuthorize.class);
        }
        return rule != null && !"isAuthenticated()".equals(rule.value());
    }

    private static boolean hasInput(PathItem item, Operation operation) {
        return operation.getRequestBody() != null
                || (operation.getParameters() != null && !operation.getParameters().isEmpty())
                || (item.getParameters() != null && !item.getParameters().isEmpty());
    }

    private static void addIfMissing(Operation operation, String status, String description) {
        if (!operation.getResponses().containsKey(status)) {
            operation.getResponses().addApiResponse(status, problem(description));
        }
    }

    private static ApiResponse problem(String description) {
        return new ApiResponse().description(description).content(new Content()
                .addMediaType("application/problem+json", new MediaType().schema(new Schema<>().$ref(PROBLEM))));
    }
}
