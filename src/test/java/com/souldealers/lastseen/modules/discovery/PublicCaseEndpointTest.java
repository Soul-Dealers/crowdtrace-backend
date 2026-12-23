package com.souldealers.lastseen.modules.discovery;

import com.souldealers.lastseen.OpenApiContractCheck;
import com.souldealers.lastseen.modules.casefile.CaseStatus;
import com.souldealers.lastseen.modules.casefile.Gender;
import com.souldealers.lastseen.modules.casefile.GhanaRegion;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.identity.SecurityUser;
import com.souldealers.lastseen.modules.identity.UserRoles;
import com.souldealers.lastseen.modules.identity.internal.repository.UserRepository;
import com.souldealers.lastseen.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.HashSet;
import java.util.Iterator;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class PublicCaseEndpointTest extends CasePostgresTestSupport {
    private static final String PATH = "/api/public/cases";
    private static final Set<String> PUBLIC_FIELDS = Set.of("id", "fullName", "age", "gender", "region",
            "lastSeenDate", "caseStatus", "presentation", "approvedAt", "resolvedAt", "thumbnailPhotoId",
            "viewCount");

    @Autowired private jakarta.persistence.EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private CaseRecordRepository cases;

    private String ownerEmail;
    private long ownerId;

    @BeforeEach
    void createOwner() {
        ownerEmail = email("owner");
        ownerId = user(ownerEmail);
    }

    @Test
    void guestCanSearchWithoutATokenAndReturnsOnlyThePublicProjection() throws Exception {
        CaseRecord visible = createCase("Kofi Mensah", ReviewStatus.APPROVED, CaseStatus.MISSING, 12);
        createCase("Private Person", ReviewStatus.SUBMITTED, null, 13);

        String body = mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Public cases retrieved successfully"))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.content[0].fullName").value("Kofi Mensah"))
                .andExpect(jsonPath("$.data.content[0].id").value(visible.getId()))
                .andReturn().getResponse().getContentAsString();
        assertPaginationContract(body);
        assertProjection(body);
    }

    @Test
    void authenticatedModeratorSeesTheSamePublicProjectionAndNoPendingCase() throws Exception {
        String marker = marker();
        createCase(marker + " Public", ReviewStatus.APPROVED, CaseStatus.MISSING, 12);
        createCase(marker + " Private", ReviewStatus.SUBMITTED, null, 13);
        String moderatorEmail = email("moderator");
        user(moderatorEmail);
        jdbc.update("UPDATE users SET role='MODERATOR' WHERE email=?", moderatorEmail);

        String body = mvc.perform(as(get(PATH).param("name", marker), moderatorEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        assertProjection(body);
    }

    @Test
    void guestOpensAnApprovedCaseAndSeesOnlyPublicFields() throws Exception {
        CaseRecord visible = createCase("Ama Owusu", ReviewStatus.APPROVED, CaseStatus.MISSING, 14);

        String body = mvc.perform(get(PATH + "/" + visible.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Public case retrieved successfully"))
                .andExpect(jsonPath("$.data.fullName").value("Ama Owusu"))
                .andExpect(jsonPath("$.data.lastSeenLocation").value("Accra"))
                .andExpect(jsonPath("$.data.publicContactNumber").value("+233200000000"))
                .andExpect(jsonPath("$.data.presentation").value("STANDARD"))
                .andExpect(jsonPath("$.data.photoIds").isEmpty())
                .andReturn().getResponse().getContentAsString();
        java.util.Set<String> fields = new java.util.HashSet<>();
        new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("data").fieldNames()
                .forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("id", "fullName", "age", "gender", "lastSeenDate", "region",
                "lastSeenLocation", "physicalDescription", "clothing", "circumstances", "caseStatus",
                "closingStatement", "publicContactNumber", "additionalContactNumbers", "approvedAt",
                "resolvedAt", "presentation", "photoIds", "viewCount");
    }

    /** The contract's public fields are exactly what is sent: none leaked, none documented but missing. */
    @Test
    void listAndDetailSendExactlyTheFieldsTheContractDocuments() throws Exception {
        CaseRecord visible = createCase("Ama Owusu", ReviewStatus.APPROVED, CaseStatus.MISSING, 12);
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var list = mapper.readTree(mvc.perform(get(PATH)).andReturn().getResponse().getContentAsString())
                .path("data").path("content").path(0);
        var detail = mapper.readTree(mvc.perform(get(PATH + "/" + visible.getId())).andReturn().getResponse()
                .getContentAsString()).path("data");

        assertThat(fieldNames(list))
                .isEqualTo(OpenApiContractCheck.documentedDataFields("get", PATH, "content", "[]"));
        assertThat(fieldNames(detail))
                .isEqualTo(OpenApiContractCheck.documentedDataFields("get", PATH + "/{caseId}"));
    }

    private static Set<String> fieldNames(com.fasterxml.jackson.databind.JsonNode node) {
        Set<String> names = new java.util.TreeSet<>();
        node.fieldNames().forEachRemaining(names::add);
        assertThat(names).isNotEmpty();
        return names;
    }

    @Test
    void guestViewsAddUpInTheDetailAndTheList() throws Exception {
        CaseRecord visible = createCase("Ama Owusu", ReviewStatus.APPROVED, CaseStatus.MISSING, 12);
        mvc.perform(get(PATH + "/" + visible.getId())).andExpect(jsonPath("$.data.viewCount").value(0));

        for (int i = 0; i < 2; i++) {
            mvc.perform(post(PATH + "/" + visible.getId() + "/views")).andExpect(status().isNoContent());
        }
        em.clear();

        mvc.perform(get(PATH + "/" + visible.getId())).andExpect(jsonPath("$.data.viewCount").value(2));
        mvc.perform(get(PATH)).andExpect(jsonPath("$.data.content[0].viewCount").value(2));
    }

    @Test
    void viewsOfNonPublicAndUnknownCasesAreNotFoundAndNotCounted() throws Exception {
        CaseRecord hidden = createCase("Private Person", ReviewStatus.SUBMITTED, null, 13);

        mvc.perform(post(PATH + "/" + hidden.getId() + "/views")).andExpect(status().isNotFound());
        mvc.perform(post(PATH + "/999999999/views")).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM case_views WHERE case_id = ?", Integer.class,
                hidden.getId())).isZero();
    }

    @Test
    void openCaseDetailListsTheExtraContactNumbersInOrder() throws Exception {
        CaseRecord open = createCase("Esi Addo", ReviewStatus.APPROVED, CaseStatus.MISSING, 14);
        jdbc.update("UPDATE cases SET additional_contact_numbers = '{0245617720,0201234567}' WHERE id = ?", open.getId());
        em.clear(); // read the row back, not the cached entity

        mvc.perform(get(PATH + "/" + open.getId()))
                .andExpect(jsonPath("$.data.additionalContactNumbers")
                        .value(org.hamcrest.Matchers.contains("0245617720", "0201234567")));
    }

    @Test
    void deceasedCaseDetailWithholdsSensitiveFields() throws Exception {
        CaseRecord deceased = createCase("Yaw Boateng", ReviewStatus.APPROVED, CaseStatus.FOUND_DECEASED, 15);
        jdbc.update("UPDATE cases SET additional_contact_numbers = '{0245617720}' WHERE id = ?", deceased.getId());
        em.clear(); // read the row back, not the cached entity

        mvc.perform(get(PATH + "/" + deceased.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.presentation").value("DECEASED_NOTICE"))
                .andExpect(jsonPath("$.data.lastSeenLocation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.publicContactNumber").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.additionalContactNumbers").isEmpty());
    }

    @Test
    void nonPublicAndUnknownCasesAreNotFound() throws Exception {
        CaseRecord pending = createCase("Pending Person", ReviewStatus.SUBMITTED, null, 16);
        CaseRecord rejected = createCase("Rejected Person", ReviewStatus.REJECTED, null, 17);

        mvc.perform(get(PATH + "/" + pending.getId())).andExpect(status().isNotFound());
        mvc.perform(get(PATH + "/" + rejected.getId())).andExpect(status().isNotFound());
        mvc.perform(get(PATH + "/999999999")).andExpect(status().isNotFound());
    }

    @Test
    void invalidEnumAndNumericParametersReturnInvalidRequest() throws Exception {
        invalid("?status=BOGUS");
        invalid("?region=MARS");
        invalid("?ageMin=abc");
        invalid("?lastSeenFrom=2026-13-01");
        invalid("?size=x");
    }

    @Test
    void invalidFiltersAndOutOfRangePagesReturnValidationFailed() throws Exception {
        validationFailed("?name=ab");
        validationFailed("?ageMin=50&ageMax=40");
        validationFailed("?page=0");
        validationFailed("?page=abc");
        validationFailed("?size=0");
        validationFailed("?size=51");
        validationFailed("?cursor=");
        validationFailed("?cursor=broken");
        validationFailed("?cursor=" + "A".repeat(129));
        validationFailed("?status=MISSING&status=");
        validationFailed("?status=");
        validationFailed("?lastSeenFrom=0000-12-31");
        mvc.perform(get(PATH).param("lastSeenTo", "+10000-01-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mvc.perform(get(PATH).param("lastSeenFrom", "9999-12-31"))
                .andExpect(status().isOk());
    }

    @Test
    void cursorContinuesForwardAndLegacyPageIsRejected() throws Exception {
        String marker = marker();
        createCase(marker + " Older", ReviewStatus.APPROVED, CaseStatus.MISSING, 10);
        createCase(marker + " Newer", ReviewStatus.APPROVED, CaseStatus.FOUND_SAFE, 11);

        String first = mvc.perform(get(PATH).param("name", marker).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.nextCursor").isString())
                .andReturn().getResponse().getContentAsString();
        String cursor = new com.fasterxml.jackson.databind.ObjectMapper().readTree(first)
                .path("data").path("nextCursor").asText();
        mvc.perform(get(PATH).param("name", marker).param("size", "1").param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value(org.hamcrest.Matchers.nullValue()));
        validationFailed("?page=1");
    }

    @Test
    void nameLengthUsesTrimmedUtf16Input() throws Exception {
        String fullName = "A".repeat(100);
        createCase(fullName, ReviewStatus.APPROVED, CaseStatus.MISSING, 12);

        mvc.perform(get(PATH).param("name", " \t" + fullName + "\t "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].fullName").value(fullName));
        mvc.perform(get(PATH).param("name", "😀😀"))
                .andExpect(status().isOk());
        mvc.perform(get(PATH).param("name", " " + "A".repeat(101) + " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void repeatedStatusParamsAreUnionedAndSortParamIsIgnored() throws Exception {
        String marker = marker();
        createCase(marker + " Missing", ReviewStatus.APPROVED, CaseStatus.MISSING, 10);
        createCase(marker + " Closed", ReviewStatus.APPROVED, CaseStatus.CLOSED, 11);
        createCase(marker + " Safe", ReviewStatus.APPROVED, CaseStatus.FOUND_SAFE, 12);

        mvc.perform(get(PATH).param("name", marker).param("status", "MISSING", "CLOSED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].caseStatus", containsInAnyOrder("MISSING", "CLOSED")));

        String regularOrder = mvc.perform(get(PATH)).andReturn().getResponse().getContentAsString();
        String suppliedSortOrder = mvc.perform(get(PATH).param("sort", "fullName,asc"))
                .andReturn().getResponse().getContentAsString();
        assertThat(suppliedSortOrder).isEqualTo(regularOrder);
    }

    private void invalid(String query) throws Exception {
        mvc.perform(get(PATH + query)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private void validationFailed(String query) throws Exception {
        mvc.perform(get(PATH + query)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private void assertProjection(String body) throws Exception {
        com.fasterxml.jackson.databind.JsonNode item = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(body).path("data").path("content").path(0);
        Set<String> actualFields = new HashSet<>();
        Iterator<String> fields = item.fieldNames();
        fields.forEachRemaining(actualFields::add);
        assertThat(actualFields).containsExactlyInAnyOrderElementsOf(PUBLIC_FIELDS);
        assertThat(item.has("reporterId")).isFalse();
        assertThat(item.has("storageKey")).isFalse();
        assertThat(item.has("lastSeenLocation")).isFalse();
        assertThat(item.has("publicContactNumber")).isFalse();
        assertThat(item.has("reviewStatus")).isFalse();
        assertThat(item.has("version")).isFalse();
    }

    private void assertPaginationContract(String body) throws Exception {
        com.fasterxml.jackson.databind.JsonNode metadata = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(body).path("data");
        Set<String> fields = new HashSet<>();
        metadata.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("content", "size", "hasNext", "nextCursor");
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        return request.header("Authorization", "Bearer " + jwt.generateToken(
                new SecurityUser(users.findByEmail(email).orElseThrow()))).contentType(MediaType.APPLICATION_JSON);
    }

    private CaseRecord createCase(String name, ReviewStatus reviewStatus, CaseStatus caseStatus, int hour) {
        LocalDateTime now = LocalDateTime.of(2026, 10, 1, hour, 0);
        return cases.saveAndFlush(CaseRecord.builder().reporterId(ownerId).fullName(name).age(24)
                .gender(Gender.MALE).lastSeenDate(LocalDate.of(2026, 9, 30)).region(GhanaRegion.GREATER_ACCRA)
                .lastSeenLocation("Accra").physicalDescription("Description").clothing("Clothes")
                .circumstances("Circumstances").publicContactNumber("+233200000000")
                .reviewStatus(reviewStatus).caseStatus(caseStatus)
                .approvedAt(reviewStatus == ReviewStatus.APPROVED ? now : null)
                .resolvedAt(caseStatus == null || caseStatus == CaseStatus.MISSING ? null : now)
                .closedAt(caseStatus == CaseStatus.CLOSED ? now : null)
                .submittedAt(now.minusDays(2)).createdAt(now.minusDays(2)).updatedAt(now.minusDays(2)).build());
    }

    private static String email(String label) {
        return "public-case-" + label + "-" + UUID.randomUUID() + "@example.com";
    }

    private static String marker() {
        return "Public " + UUID.randomUUID();
    }
}
