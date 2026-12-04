package com.souldealers.crowdtracebackend;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.mockmvc.MockMvcRequest;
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Checks every MockMvc response in the test suite against the committed contract (docs/api/openapi.json), so the
 * documented statuses, content types and bodies cannot drift from what the endpoints really return. Requests are not
 * checked: tests send invalid ones on purpose. Registered for every test context through META-INF/spring.factories.
 */
public final class OpenApiContractCheck implements ContextCustomizerFactory {

    /** Opt-in (-Dopenapi.contract.check=true) until the CT-037 survey findings are fixed; then always on. */
    private static final boolean ENABLED = Boolean.getBoolean("openapi.contract.check");
    private static OpenApiInteractionValidator validator;

    @Override
    public ContextCustomizer createContextCustomizer(Class<?> testClass, List<ContextConfigurationAttributes> configs) {
        return Customizer.INSTANCE;
    }

    static void check(MvcResult result) {
        String uri = result.getRequest().getRequestURI();
        if (!ENABLED || !uri.startsWith("/api/")) {
            return;
        }
        ValidationReport report = validator().validate(MockMvcRequest.of(result.getRequest()),
                MockMvcResponse.of(result.getResponse()));
        if (report.hasErrors()) {
            String messages = report.getMessages().stream()
                    .filter(m -> m.getLevel() == ValidationReport.Level.ERROR)
                    .map(m -> m.getKey() + ": " + m.getMessage()).collect(Collectors.joining("\n  "));
            throw new AssertionError(result.getRequest().getMethod() + " " + uri + " -> "
                    + result.getResponse().getStatus() + " does not match docs/api/openapi.json:\n  " + messages);
        }
    }

    private static synchronized OpenApiInteractionValidator validator() {
        if (validator == null) {
            try {
                validator = OpenApiInteractionValidator
                        .createForInlineApiSpecification(Files.readString(OpenApiSnapshotTest.SNAPSHOT))
                        .withLevelResolver(LevelResolver.create()
                                .withLevel("validation.request", ValidationReport.Level.IGNORE).build())
                        .build();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return validator;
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
