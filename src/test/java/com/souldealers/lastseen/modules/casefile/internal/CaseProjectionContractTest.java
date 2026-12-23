package com.souldealers.lastseen.modules.casefile.internal;

import org.junit.jupiter.api.Test;
import com.souldealers.lastseen.modules.casefile.CaseStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static com.souldealers.lastseen.modules.casefile.internal.CaseProjectionFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

class CaseProjectionContractTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void publicJsonHasExactlyThePublicFields() {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(CaseMapper.toPublic(fullCase(), List.of(7L, 9L), 5)));
        assertThat(json.propertyNames()).containsExactlyInAnyOrder(
                "id", "fullName", "age", "gender", "lastSeenDate", "region", "lastSeenLocation",
                "physicalDescription", "clothing", "circumstances", "caseStatus", "closingStatement",
                "publicContactNumber", "additionalContactNumbers", "approvedAt", "resolvedAt", "presentation", "photoIds",
                "viewCount");
        assertThat(json.get("photoIds").toString()).isEqualTo("[7,9]");
        assertThat(json.get("fullName").asText()).isEqualTo("Kofi Mensah");
        assertThat(json.get("lastSeenDate").asText()).isEqualTo("2026-09-30");
        assertThat(json.get("resolvedAt").asText()).isEqualTo("2026-10-01T09:00:00");
        assertThat(json.get("presentation").asText()).isEqualTo("STANDARD");
    }

    @Test
    void deceasedPublicProjectionWithholdsGranularDetailsAndUsesNoticePresentation() {
        var deceased = fullCase();
        deceased.setCaseStatus(CaseStatus.FOUND_DECEASED);

        JsonNode json = mapper.readTree(mapper.writeValueAsString(CaseMapper.toPublic(deceased, List.of(), 0)));

        assertThat(json.get("lastSeenLocation").isNull()).isTrue();
        assertThat(json.get("physicalDescription").isNull()).isTrue();
        assertThat(json.get("clothing").isNull()).isTrue();
        assertThat(json.get("circumstances").isNull()).isTrue();
        assertThat(json.get("publicContactNumber").isNull()).isTrue();
        assertThat(json.get("presentation").asText()).isEqualTo("DECEASED_NOTICE");
        assertThat(json.get("fullName").asText()).isEqualTo("Kofi Mensah");
        assertThat(json.get("lastSeenDate").asText()).isEqualTo("2026-09-30");
        assertThat(json.get("closingStatement").asText()).isEqualTo("Statement");
    }

    @Test
    void publicJsonCarriesNoAdminOnlyValue() {
        String json = mapper.writeValueAsString(CaseMapper.toPublic(fullCase(), List.of(), 0));
        assertThat(json).doesNotContain(MEDICAL, ASSOCIATES, VEHICLE, SOCIALS, RELATION, EMAIL, STORAGE_KEY)
                .doesNotContain("reporterId", "priorityMinor", "duplicateFlag", "reviewStatus", "submittedAt",
                        "takedownReason", "takenDownBy", "takenDownAt");
    }

    @Test
    void reporterJsonHasTheirDetailsButNoReviewFlags() {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(CaseMapper.toReporter(fullCase(), fullDetails(), List.of(), null)));
        assertThat(json.propertyNames()).containsExactlyInAnyOrder(
                "id", "fullName", "age", "gender", "lastSeenDate", "region", "lastSeenLocation",
                "physicalDescription", "clothing", "circumstances", "publicContactNumber", "additionalContactNumbers", "reviewStatus",
                "caseStatus", "closingStatement", "submittedAt", "approvedAt", "sensitiveDetails", "version",
                "resolvedAt", "closedAt", "photoIds", "edit");
        assertThat(json.get("sensitiveDetails").propertyNames()).containsExactlyInAnyOrder(
                "reporterRelationship", "medicalConditions", "knownAssociates", "vehicleInfo", "socialMediaHandles");
        assertThat(json.get("sensitiveDetails").get("medicalConditions").asText()).isEqualTo(MEDICAL);
        assertThat(json.get("sensitiveDetails").get("reporterRelationship").asText()).isEqualTo(RELATION);
        assertThat(json.get("sensitiveDetails").get("knownAssociates").asText()).isEqualTo(ASSOCIATES);
        assertThat(json.get("sensitiveDetails").get("vehicleInfo").asText()).isEqualTo(VEHICLE);
        assertThat(json.get("sensitiveDetails").get("socialMediaHandles").asText()).isEqualTo(SOCIALS);
        assertThat(json.get("version").asLong()).isEqualTo(3L);
        assertThat(json.get("resolvedAt").asText()).isEqualTo("2026-10-01T09:00:00");
        assertThat(json.get("closedAt").asText()).isEqualTo("2026-10-01T09:00:00");
        assertThat(json.has("takedownReason")).isFalse();
    }

    @Test
    void reporterMapsACaseWhoseSensitiveDetailsWerePurged() {
        assertThat(CaseMapper.toReporter(fullCase(), null, List.of(), null).sensitiveDetails()).isNull();
    }

    @Test
    void reporterSummaryHasNoSensitiveOrFlagFields() {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(CaseMapper.toReporterSummary(fullCase())));
        assertThat(json.propertyNames()).containsExactlyInAnyOrder("id", "fullName", "reviewStatus", "caseStatus", "submittedAt");
        assertThat(json.get("reviewStatus").asText()).isEqualTo("APPROVED");
    }

    @Test
    void adminJsonHasEverythingExceptStorageKeys() {
        String raw = mapper.writeValueAsString(CaseMapper.toAdmin(
                fullCase(), fullDetails(), EMAIL, List.of(reportFile()), List.of(consent()), null));
        assertThat(raw).contains(MEDICAL, ASSOCIATES, VEHICLE, SOCIALS, RELATION, EMAIL,
                "\"priorityMinor\":true", "\"duplicateFlag\":true")
                .doesNotContain(STORAGE_KEY, "storageKey", "checksum", "uploadedBy");
        JsonNode json = mapper.readTree(raw);
        assertThat(json.get("reporterId").asLong()).isEqualTo(42L);
        assertThat(json.get("version").asLong()).isEqualTo(3L);
        assertThat(json.get("takedownReason").asText()).isEqualTo("SENTINEL-TAKEDOWN-REASON");
        assertThat(json.get("takenDownBy").asLong()).isEqualTo(99L);
        assertThat(json.get("takenDownAt").asText()).isEqualTo("2026-10-01T09:00:00");
        assertThat(json.get("files").get(0).propertyNames()).containsExactlyInAnyOrder(
                "id", "purpose", "visibility", "contentType", "sizeBytes", "uploadedAt");
        assertThat(json.get("files").get(0).get("purpose").asText()).isEqualTo("REPORT");
        assertThat(json.get("files").get(0).get("sizeBytes").asLong()).isEqualTo(123L);
        assertThat(json.get("consents").get(0).propertyNames()).containsExactlyInAnyOrder(
                "consentType", "consentVersion", "source", "acceptedAt");
        assertThat(json.get("consents").get(0).get("consentVersion").asText()).isEqualTo("v1");
    }

    @Test
    void standaloneFileMetadataJsonHasExactlyTheSafeFields() {
        var file = reportFile();
        String raw = mapper.writeValueAsString(CaseMapper.toFileMetadata(file));
        assertThat(raw).doesNotContain(file.getStorageKey(), file.getChecksumSha256(),
                "storageKey", "checksum", "uploadedBy", "caseId", "attachedAt", "deletedAt");
        JsonNode json = mapper.readTree(raw);
        assertThat(json.propertyNames()).containsExactlyInAnyOrder(
                "id", "purpose", "visibility", "contentType", "sizeBytes", "uploadedAt");
        assertThat(json.get("id").asLong()).isEqualTo(file.getId());
        assertThat(json.get("purpose").asText()).isEqualTo("REPORT");
        assertThat(json.get("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(json.get("contentType").asText()).isEqualTo("application/pdf");
        assertThat(json.get("sizeBytes").asLong()).isEqualTo(123L);
        assertThat(json.get("uploadedAt").asText()).isEqualTo("2026-10-01T09:00:00");
    }

    @Test
    void mapsACaseWhoseSensitiveDetailsWerePurged() {
        assertThat(CaseMapper.toReporter(fullCase(), null, List.of(), null).sensitiveDetails()).isNull();
        var admin = CaseMapper.toAdmin(fullCase(), null, null, List.of(), List.of(), null);
        assertThat(admin.sensitiveDetails()).isNull();
        assertThat(admin.reporterAccountEmail()).isNull();
        assertThat(admin.files()).isEmpty();
        assertThat(admin.consents()).isEmpty();
    }

    @Test
    void adminSummaryCarriesFlagsButNoSensitiveData() {
        String raw = mapper.writeValueAsString(CaseMapper.toAdminSummary(fullCase()));
        assertThat(raw).contains("priorityMinor", "duplicateFlag").doesNotContain(MEDICAL, EMAIL);
        assertThat(mapper.readTree(raw).propertyNames()).containsExactlyInAnyOrder(
                "id", "fullName", "age", "region", "reviewStatus", "priorityMinor", "duplicateFlag", "submittedAt");
    }

}
