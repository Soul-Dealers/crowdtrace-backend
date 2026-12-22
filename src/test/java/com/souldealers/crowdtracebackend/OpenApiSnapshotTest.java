package com.souldealers.crowdtracebackend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The API contract is the committed docs/api/openapi.json. The web client is generated from it and CI diffs it for
 * breaking changes, so the live spec must match it exactly. After an intended change, rewrite it with
 * {@code ./mvnw test -Dtest=OpenApiSnapshotTest -Dopenapi.snapshot.update=true} and review the diff.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "cors.allowed-origins=http://localhost")
class OpenApiSnapshotTest {

    static final Path SNAPSHOT = Path.of("docs/api/openapi.json");

    private static final JsonMapper CANONICAL = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    @Autowired
    private MockMvc mockMvc;

    @Test
    void liveSpecMatchesCommittedSnapshot() throws Exception {
        String live = canonical(mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));

        if (Boolean.getBoolean("openapi.snapshot.update")) {
            Files.writeString(SNAPSHOT, live);
            return;
        }
        String committed = Files.exists(SNAPSHOT) ? Files.readString(SNAPSHOT) : "";
        if (!live.equals(committed)) {
            Files.createDirectories(Path.of("target"));
            Files.writeString(Path.of("target/openapi.actual.json"), live);
        }
        assertThat(live)
                .as("The live OpenAPI spec differs from %s (live copy: target/openapi.actual.json). If the change is "
                        + "intended, rerun with -Dopenapi.snapshot.update=true, then pnpm api:types", SNAPSHOT)
                .isEqualTo(committed);
    }

    static String canonical(String json) {
        return CANONICAL.writeValueAsString(CANONICAL.readValue(json, Object.class)) + "\n";
    }
}
