package com.souldealers.crowdtracebackend;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.mockmvc.MockMvcRequest;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.mockmvc.MockMvcResponse;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Checks every MockMvc response in the test suite against the committed contract (docs/api/openapi.json), so the
 * documented statuses, content types and bodies cannot drift from what the endpoints really return. Requests are not
 * checked: tests send invalid ones on purpose. Registered for every test context through META-INF/spring.factories.
 * Tests that build MockMvc with standaloneSetup bypass it.
 */
public final class OpenApiContractCheck implements ContextCustomizerFactory {

    private static OpenApiInteractionValidator validator;

    @Override
    public ContextCustomizer createContextCustomizer(Class<?> testClass, List<ContextConfigurationAttributes> configs) {
        return Customizer.INSTANCE;
    }

    /**
     * The property names the contract documents for an operation's 200 {@code data}, or for what {@code under}
     * points to inside it (for example "content", "[]" for a page's items).
     */
    public static Set<String> documentedDataFields(String verb, String path, String... under) {
        JsonNode spec = JsonMapper.builder().build().readTree(read());
        JsonNode schema = resolve(spec, spec.path("paths").path(path).path(verb).path("responses").path("200")
                .path("content").path("application/json").path("schema"));
        schema = resolve(spec, schema.path("properties").path("data"));
        for (String step : under) {
            schema = resolve(spec, step.equals("[]") ? schema.path("items") : schema.path("properties").path(step));
        }
        return new TreeSet<>(schema.path("properties").propertyNames());
    }

    private static JsonNode resolve(JsonNode spec, JsonNode schema) {
        return schema.has("$ref") ? spec.at(schema.get("$ref").asString().substring(1)) : schema;
    }

    static void check(MvcResult result) {
        String uri = result.getRequest().getRequestURI();
        if (uri.startsWith("/api/")) {
            report(result.getRequest().getMethod() + " " + uri + " -> " + result.getResponse().getStatus(),
                    validator().validate(MockMvcRequest.of(result.getRequest()), MockMvcResponse.of(result.getResponse())));
        }
    }

    /** Checks a response received over real HTTP, for limits only the servlet container enforces. */
    public static void check(String method, String path, HttpResponse<String> response) {
        SimpleResponse.Builder captured = SimpleResponse.Builder.status(response.statusCode()).withBody(response.body());
        response.headers().map().forEach(captured::withHeader);
        report(method + " " + path + " -> " + response.statusCode(), validator().validateResponse(path,
                Request.Method.valueOf(method), captured.build()));
    }

    private static void report(String exchange, ValidationReport report) {
        if (report.hasErrors()) {
            String messages = report.getMessages().stream()
                    .filter(m -> m.getLevel() == ValidationReport.Level.ERROR)
                    .map(m -> m.getKey() + m.getContext().flatMap(c -> c.getPointers()).map(p -> " at " + p.getInstance())
                            .orElse("") + ": " + m.getMessage())
                    .collect(Collectors.joining("\n  "));
            throw new AssertionError(exchange + " does not match docs/api/openapi.json:\n  " + messages);
        }
    }

    private static synchronized OpenApiInteractionValidator validator() {
        if (validator == null) {
            validator = OpenApiInteractionValidator.createForInlineApiSpecification(read())
                    .withLevelResolver(LevelResolver.create()
                            .withLevel("validation.request", ValidationReport.Level.IGNORE).build())
                    .build();
        }
        return validator;
    }

    private static String read() {
        try {
            return Files.readString(OpenApiSnapshotTest.SNAPSHOT);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private enum Customizer implements ContextCustomizer {
        INSTANCE;

        @Override
        public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
            context.getBeanFactory().registerSingleton("openApiContractCheck",
                    (MockMvcBuilderCustomizer) builder -> builder.alwaysDo(OpenApiContractCheck::check));
        }
    }
}
