package com.souldealers.lastseen.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Configuration
public class OpenApiConfig {

    private static final String PLANNED_DESCRIPTION =
            "Contract placeholder only. This operation is planned and not implemented in the current runtime. "
                    + "No controller exists yet; implementation is scheduled for a later domain phase.";

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("LastSeen API")
                        .version("0.1.0")
                        .description("Backend API for the LastSeen missing-persons registry."))
                .servers(List.of(new Server()
                        .url("http://localhost:8080")
                        .description("Local development server")))
                .tags(new ArrayList<>(List.of(
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Operations")
                                .description("Application health probes."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Authentication")
                                .description("Sign-up, sign-in, one-time codes, password reset and the current session."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Identity")
                                .description("Accounts, profiles and verification badges."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Public Cases")
                                .description("Approved cases anyone can browse, with their photos. No token needed."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Case Submission")
                                .description("A registered user's own cases: uploads, submission, status updates and closing statements."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Case Discussion")
                                .description("Public comments on approved cases, and reports of abusive comments."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Sightings")
                                .description("Private sightings sent to a missing person's family, with photos."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Case Follows")
                                .description("Following cases to get notified about their updates."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Notifications")
                                .description("The signed-in user's in-app notifications."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Comment Moderation")
                                .description("Moderators handling reported comments."),
                        new io.swagger.v3.oas.models.tags.Tag()
                                .name("Administration")
                                .description("Moderator and Super Admin tools: review, lifecycle, all cases, users, verification, retention and the audit log."))))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .name("bearerAuth")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT"))
                        .schemas(reusableSchemas()))
                .paths(contractPaths());
    }

    private Map<String, Schema> reusableSchemas() {
        Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("ProblemDetail", problemDetailSchema());
        schemas.put("ApiResponse", apiResponseSchema());
        schemas.put("PagedResponse", pagedResponseSchema());
        schemas.put("UserResponse", userResponseSchema());
        schemas.put("UserApiResponse", caseResponseEnvelope("Single user profile",
                "#/components/schemas/UserResponse"));
        schemas.put("LoginResponse", loginResponseSchema());
        schemas.put("LoginApiResponse", caseResponseEnvelope("Issued access token and identity",
                "#/components/schemas/LoginResponse"));
        schemas.put("GenericResponseMessage", genericResponseMessageSchema());
        schemas.put("GenericMessageApiResponse", caseResponseEnvelope("Confirmation message",
                "#/components/schemas/GenericResponseMessage"));
        schemas.put("UserPageResponse", userPageResponseSchema());
        schemas.put("UserListResponse", userListResponseSchema());
        schemas.put("VerificationRequestResponse", verificationRequestResponseSchema());
        schemas.put("VerificationRequestApiResponse", caseResponseEnvelope("Submitted verification request",
                "#/components/schemas/VerificationRequestResponse"));
        schemas.put("AdminVerificationRequestResponse", adminVerificationRequestResponseSchema());
        schemas.put("VerificationRequestListResponse", verificationRequestListResponseSchema());
        schemas.put("AdminVerificationPageResponse", adminVerificationPageResponseSchema());
        schemas.put("AdminVerificationListResponse", adminVerificationListResponseSchema());
        schemas.put("AdminVerificationDecisionResponse", adminVerificationDecisionResponseSchema());
        schemas.put("HealthResponse", healthResponseSchema());
        schemas.put("CaseFileUploadRequest", caseFileUploadRequestSchema());
        schemas.put("CaseFileMetadataResponse", caseFileMetadataResponseSchema());
        schemas.put("CaseFileUploadResponse", caseResponseEnvelope("Safe uploaded-file metadata",
                "#/components/schemas/CaseFileMetadataResponse"));
        schemas.put("CaseSubmissionRequest", caseSubmissionRequestSchema());
        schemas.put("SensitiveDetailsInput", sensitiveDetailsInputSchema());
        schemas.put("ConsentInput", consentInputSchema());
        schemas.put("CaseSubmissionResponse", caseSubmissionResponseSchema());
        schemas.put("CaseSubmissionApiResponse", caseResponseEnvelope("Case submission confirmation",
                "#/components/schemas/CaseSubmissionResponse"));
        schemas.put("AdminCaseSummaryResponse", adminCaseSummarySchema());
        schemas.put("ReviewQueuePageResponse", reviewQueuePageSchema());
        schemas.put("ReviewQueueListResponse", caseResponseEnvelope("Review queue page",
                "#/components/schemas/ReviewQueuePageResponse"));
        schemas.put("ReviewEvidenceResponse", reviewEvidenceSchema());
        schemas.put("DuplicateMatchResponse", duplicateMatchSchema());
        schemas.put("CaseReviewHistoryResponse", reviewHistorySchema());
        schemas.put("ReviewCaseDetailResponse", reviewCaseDetailSchema());
        schemas.put("ReviewCaseDetailApiResponse", caseResponseEnvelope("Case with evidence, matches and history",
                "#/components/schemas/ReviewCaseDetailResponse"));
        schemas.put("SignedFileUrl", new ObjectSchema()
                .description("Short-lived download link; whoever holds it can download the file until expiresAt.")
                .addProperties("url", new StringSchema().format("uri"))
                .addProperties("expiresAt", withOffset(new StringSchema().format("date-time")))
                .required(List.of("url", "expiresAt")));
        schemas.put("SignedFileUrlApiResponse", caseResponseEnvelope("Download link",
                "#/components/schemas/SignedFileUrl"));
        schemas.put("CaseReviewDecisionResponse", reviewDecisionSchema());
        schemas.put("CaseReviewDecisionApiResponse", caseResponseEnvelope("Recorded review decision",
                "#/components/schemas/CaseReviewDecisionResponse"));
        schemas.put("UpdateCaseStatusRequest", lifecycleStatusRequestSchema());
        schemas.put("SetClosingStatementRequest", closingStatementRequestSchema());
        schemas.put("TakeDownCaseRequest", takeDownRequestSchema());
        schemas.put("RestoreCaseRequest", restoreRequestSchema());
        schemas.put("SensitiveDetailsResponse", sensitiveDetailsResponseSchema());
        schemas.put("PublicCaseResponse", publicCaseResponseSchema());
        schemas.put("PublicCaseSummaryResponse", publicCaseSummarySchema());
        schemas.put("PublicCaseCursorResponse", publicCaseCursorSchema());
        schemas.put("PublicCaseListResponse", caseResponseEnvelope("Public case cursor page",
                "#/components/schemas/PublicCaseCursorResponse"));
        schemas.put("PublicHomeResponse", new ObjectSchema()
                .addProperties("featured", publicCaseSummaryList())
                .addProperties("recentlyMissing", publicCaseSummaryList())
                .addProperties("stillMissing", publicCaseSummaryList())
                .addProperties("recentlyFoundSafe", publicCaseSummaryList())
                .addProperties("openCount", new IntegerSchema().format("int64"))
                .addProperties("foundSafeCount", new IntegerSchema().format("int64"))
                .required(List.of("featured", "recentlyMissing", "stillMissing", "recentlyFoundSafe", "openCount",
                        "foundSafeCount")));
        schemas.put("PublicHomeApiResponse", caseResponseEnvelope("Home page cases",
                "#/components/schemas/PublicHomeResponse"));
        schemas.put("FeatureCaseRequest", new ObjectSchema()
                .addProperties("reason", new StringSchema().minLength(1).maxLength(200)
                        .description("Internal; never shown publicly. Trimmed before the length check."))
                .required(List.of("reason")));
        schemas.put("CaseFeatureResponse", caseFeatureSchema());
        schemas.put("CaseFeatureApiResponse", caseResponseEnvelope("The case's current feature",
                "#/components/schemas/CaseFeatureResponse"));
        schemas.put("PublicUserResponse", publicUserSchema());
        schemas.put("CommentResponse", commentSchema());
        schemas.put("CommentCursorResponse", cursorSchema("#/components/schemas/CommentResponse"));
        schemas.put("CommentListResponse", caseResponseEnvelope("Case comment cursor page",
                "#/components/schemas/CommentCursorResponse"));
        schemas.put("CommentApiResponse", caseResponseEnvelope("Posted comment",
                "#/components/schemas/CommentResponse"));
        schemas.put("CommentReportResponse", new ObjectSchema()
                .addProperties("reportId", new IntegerSchema().format("int64"))
                .addProperties("status", new StringSchema()._enum(List.of("OPEN")))
                .required(List.of("reportId", "status")));
        schemas.put("CommentReportApiResponse", caseResponseEnvelope("The caller's open report",
                "#/components/schemas/CommentReportResponse"));
        schemas.put("CommentCountResponse", new ObjectSchema()
                .addProperties("topLevel", new IntegerSchema().format("int64")).required(List.of("topLevel")));
        schemas.put("CommentCountApiResponse", caseResponseEnvelope("Case comment count",
                "#/components/schemas/CommentCountResponse"));
        schemas.put("SubmitSightingRequest", new ObjectSchema()
                .addProperties("seenOn", new StringSchema().format("date")
                        .description("Between the case's last seen date and today (Africa/Accra)"))
                .addProperties("region", regionSchema())
                .addProperties("area", new StringSchema().minLength(1).maxLength(80).description("Trimmed first"))
                .addProperties("details", new StringSchema().minLength(1).maxLength(1000).description("Trimmed first"))
                .addProperties("photoFileIds", new ArraySchema().items(new IntegerSchema().format("int64"))
                        .maxItems(3).description("The caller's own SIGHTING_PHOTO uploads; may be omitted"))
                .required(List.of("seenOn", "region", "area", "details")));
        schemas.put("OwnSightingResponse", new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("seenOn", new StringSchema().format("date"))
                .addProperties("area", new StringSchema())
                .addProperties("state", new StringSchema()._enum(List.of("RECEIVED", "CHECKED", "HELPED", "NOT_A_MATCH"))
                        .description("CHECKED hides the result while the family hides sighting areas"))
                .addProperties("reason", nullableRef("#/components/schemas/SightingReason"))
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .required(List.of("id", "seenOn", "area", "state", "createdAt")));
        schemas.put("SightingReason", new StringSchema()._enum(List.of("SOMEONE_ELSE", "NOT_ENOUGH_DETAIL", "ALREADY_REPORTED"))
                .description("Why a sighting was not a match; absent or null when none was given"));
        schemas.put("OwnCaseSightingResponse", new ObjectSchema()
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("caseFullName", new StringSchema())
                .addProperties("sighting", new Schema<>().$ref("#/components/schemas/OwnSightingResponse"))
                .required(List.of("caseId", "caseFullName", "sighting")));
        schemas.put("OwnCaseSightingCursorResponse", cursorSchema("#/components/schemas/OwnCaseSightingResponse"));
        schemas.put("OwnSightingsResponse", new ObjectSchema()
                .addProperties("helped", new IntegerSchema().format("int64")
                        .description("Leaves out cases whose family hides sighting areas"))
                .addProperties("sightings", new Schema<>().$ref("#/components/schemas/OwnCaseSightingCursorResponse"))
                .required(List.of("helped", "sightings")));
        schemas.put("OwnSightingsApiResponse", caseResponseEnvelope("The caller's sightings across cases",
                "#/components/schemas/OwnSightingsResponse"));
        schemas.put("SenderRecordResponse", new ObjectSchema()
                .description("The unnamed sender's track record; moderators only")
                .addProperties("memberSince", new StringSchema().format("date"))
                .addProperties("helped", new IntegerSchema().format("int64"))
                .required(List.of("memberSince", "helped")));
        schemas.put("OwnSightingApiResponse", caseResponseEnvelope("The sent sighting",
                "#/components/schemas/OwnSightingResponse"));
        schemas.put("OwnSightingList", new ArraySchema()
                .items(new Schema<>().$ref("#/components/schemas/OwnSightingResponse")));
        schemas.put("OwnSightingListApiResponse", caseResponseEnvelope("The caller's sightings of the case",
                "#/components/schemas/OwnSightingList"));
        schemas.put("SightingDetailResponse", new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("seenOn", new StringSchema().format("date"))
                .addProperties("region", regionSchema())
                .addProperties("area", new StringSchema())
                .addProperties("details", new StringSchema())
                .addProperties("verdict", new StringSchema()._enum(List.of("UNCHECKED", "CREDIBLE", "NOT_CREDIBLE")))
                .addProperties("publicArea", new StringSchema().nullable(true)
                        .description("Set exactly when the verdict is CREDIBLE"))
                .addProperties("photoFileIds", new ArraySchema().items(new IntegerSchema().format("int64"))
                        .description("In the order sent; fetch each from the sighting photo path"))
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .addProperties("checkedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("reason", nullableRef("#/components/schemas/SightingReason"))
                .addProperties("senderRecord", nullableRef("#/components/schemas/SenderRecordResponse"))
                .required(List.of("id", "seenOn", "region", "area", "details", "verdict", "photoFileIds",
                        "createdAt")));
        schemas.put("SightingDetailApiResponse", caseResponseEnvelope("The sighting",
                "#/components/schemas/SightingDetailResponse"));
        schemas.put("SightingDetailList", new ArraySchema()
                .items(new Schema<>().$ref("#/components/schemas/SightingDetailResponse")));
        schemas.put("SightingDetailListApiResponse", caseResponseEnvelope("Sightings of the case",
                "#/components/schemas/SightingDetailList"));
        schemas.put("MarkSightingRequest", new ObjectSchema()
                .addProperties("verdict", new StringSchema()._enum(List.of("CREDIBLE", "NOT_CREDIBLE"))
                        .description("UNCHECKED is refused"))
                .addProperties("publicArea", new StringSchema().minLength(1).maxLength(60).nullable(true)
                        .description("Required for CREDIBLE, trimmed first; ignored for NOT_CREDIBLE"))
                .addProperties("reason", new StringSchema().nullable(true)
                        ._enum(List.of("SOMEONE_ELSE", "NOT_ENOUGH_DETAIL", "ALREADY_REPORTED"))
                        .description("Optional for NOT_CREDIBLE and shown to the sender; ignored for CREDIBLE"))
                .required(List.of("verdict")));
        schemas.put("DayCount", new ObjectSchema()
                .addProperties("date", new StringSchema().format("date"))
                .addProperties("count", new IntegerSchema().format("int32"))
                .required(List.of("date", "count")));
        schemas.put("PublicSighting", new ObjectSchema()
                .addProperties("seenOn", new StringSchema().format("date"))
                .addProperties("publicArea", new StringSchema().nullable(true)
                        .description("The family's public place; null when areas are hidden"))
                .required(List.of("seenOn")));
        schemas.put("PublicSightingsResponse", new ObjectSchema()
                .addProperties("last14Days", new ArraySchema()
                        .items(new Schema<>().$ref("#/components/schemas/DayCount"))
                        .description("Exactly 14 days ending today, zeros included"))
                .addProperties("recent", new ArraySchema()
                        .items(new Schema<>().$ref("#/components/schemas/PublicSighting"))
                        .description("Credible sightings, newest seen date first, at most 10"))
                .required(List.of("last14Days", "recent")));
        schemas.put("PublicSightingsApiResponse", caseResponseEnvelope("Credible sightings for the case page",
                "#/components/schemas/PublicSightingsResponse"));
        schemas.put("SightingSettingsRequest", new ObjectSchema()
                .addProperties("areasHidden", new BooleanSchema()).required(List.of("areasHidden")));
        schemas.put("SightingSettingsResponse", new ObjectSchema()
                .addProperties("areasHidden", new BooleanSchema()).required(List.of("areasHidden")));
        schemas.put("SightingSettingsApiResponse", caseResponseEnvelope("The sighting settings",
                "#/components/schemas/SightingSettingsResponse"));
        schemas.put("SightingQueueItem", new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("caseFullName", new StringSchema())
                .addProperties("seenOn", new StringSchema().format("date"))
                .addProperties("region", regionSchema())
                .addProperties("area", new StringSchema())
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .required(List.of("id", "caseId", "caseFullName", "seenOn", "region", "area", "createdAt")));
        schemas.put("SightingQueueCursorResponse", cursorSchema("#/components/schemas/SightingQueueItem"));
        schemas.put("SightingQueueListApiResponse", caseResponseEnvelope("Unchecked sightings cursor page",
                "#/components/schemas/SightingQueueCursorResponse"));
        schemas.put("FollowedCaseResponse", new ObjectSchema()
                .addProperties("followedCase", new Schema<>().$ref("#/components/schemas/PublicCaseSummaryResponse"))
                .addProperties("followedAt", new StringSchema().format("date-time"))
                .required(List.of("followedCase", "followedAt")));
        schemas.put("FollowStateResponse", new ObjectSchema()
                .addProperties("following", new BooleanSchema()).required(List.of("following")));
        schemas.put("FollowStateApiResponse", caseResponseEnvelope("Follow state",
                "#/components/schemas/FollowStateResponse"));
        schemas.put("FollowedCaseCursorResponse", cursorSchema("#/components/schemas/FollowedCaseResponse"));
        schemas.put("FollowedCaseListResponse", caseResponseEnvelope("Followed case cursor page",
                "#/components/schemas/FollowedCaseCursorResponse"));
        schemas.put("InAppNotificationResponse", inAppNotificationSchema());
        schemas.put("InAppNotificationCursorResponse", cursorSchema("#/components/schemas/InAppNotificationResponse"));
        schemas.put("InAppNotificationListResponse", caseResponseEnvelope("Notification cursor page",
                "#/components/schemas/InAppNotificationCursorResponse"));
        schemas.put("AdminUserResponse", new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("displayName", new StringSchema())
                .addProperties("email", new StringSchema())
                .addProperties("role", new StringSchema()._enum(List.of("REGISTERED_USER", "MODERATOR", "SUPER_ADMIN")))
                .addProperties("status", new StringSchema()._enum(List.of("PENDING_VERIFICATION", "ACTIVE", "SUSPENDED",
                        "INACTIVE", "DEACTIVATED")))
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .required(List.of("id", "displayName", "email", "role", "status", "createdAt")));
        schemas.put("AdminUserDetailResponse", new ObjectSchema()
                .addProperties("user", new Schema<>().$ref("#/components/schemas/AdminUserResponse"))
                .addProperties("avatarSeed", new StringSchema().format("uuid"))
                .addProperties("badgeType", nullableString().description("The badge the user holds now"))
                .addProperties("verificationRequests", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/AdminVerificationRequestResponse")))
                .required(List.of("user", "avatarSeed", "badgeType", "verificationRequests")));
        schemas.put("AdminUserDetailApiResponse", caseResponseEnvelope("A user's details",
                "#/components/schemas/AdminUserDetailResponse"));
        schemas.put("AdminUserCursorResponse", cursorSchema("#/components/schemas/AdminUserResponse"));
        schemas.put("AdminUserListResponse", caseResponseEnvelope("Super Admin user cursor page",
                "#/components/schemas/AdminUserCursorResponse"));
        schemas.put("AdminCaseListItem", new ObjectSchema()
                .description("One admin case table row; carries no reporter identity or free-text details")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema())
                .addProperties("gender", new StringSchema()._enum(List.of("MALE", "FEMALE", "UNKNOWN")))
                .addProperties("region", new StringSchema())
                .addProperties("reviewStatus", new StringSchema()._enum(List.of("SUBMITTED", "UNDER_REVIEW",
                        "APPROVED", "REJECTED", "TAKEN_DOWN")))
                .addProperties("caseStatus", new StringSchema().nullable(true)._enum(List.of("MISSING",
                        "FOUND_SAFE", "FOUND_DECEASED", "CLOSED")))
                .addProperties("priorityMinor", new BooleanSchema())
                .addProperties("duplicateFlag", new BooleanSchema())
                .addProperties("submittedAt", new StringSchema().format("date-time"))
                .addProperties("approvedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("resolvedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("closedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("updatedAt", new StringSchema().format("date-time"))
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .required(List.of("id", "fullName", "age", "gender", "region", "reviewStatus", "priorityMinor",
                        "duplicateFlag", "submittedAt", "updatedAt", "lastSeenDate")));
        schemas.put("AdminCaseCursorResponse", cursorSchema("#/components/schemas/AdminCaseListItem"));
        schemas.put("AdminCaseListResponse", caseResponseEnvelope("Admin case table cursor page",
                "#/components/schemas/AdminCaseCursorResponse"));
        schemas.put("AdminAuditEventResponse", new ObjectSchema()
                .description("One audit event; actorEmail is null for the system actor")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("occurredAt", new StringSchema().format("date-time"))
                .addProperties("actorId", new IntegerSchema().format("int64").nullable(true))
                .addProperties("actorEmail", new StringSchema().nullable(true))
                .addProperties("actorRole", new StringSchema()._enum(List.of("REGISTERED_USER", "MODERATOR",
                        "SUPER_ADMIN", "SYSTEM")))
                .addProperties("action", new StringSchema())
                .addProperties("targetType", new StringSchema())
                .addProperties("targetId", new IntegerSchema().format("int64"))
                .addProperties("targetEmail", new StringSchema().nullable(true)
                        .description("The target account's email, for USER targets only"))
                .addProperties("metadata", new ObjectSchema().additionalProperties(true))
                .addProperties("correlationId", new StringSchema().nullable(true))
                .addProperties("correctedBy", new IntegerSchema().format("int64").nullable(true))
                .required(List.of("id", "occurredAt", "actorRole", "action", "targetType", "targetId",
                        "metadata")));
        schemas.put("AdminAuditEventCursorResponse", cursorSchema("#/components/schemas/AdminAuditEventResponse"));
        schemas.put("AdminAuditEventListResponse", caseResponseEnvelope("Audit log cursor page",
                "#/components/schemas/AdminAuditEventCursorResponse"));
        schemas.put("AuditActionList", new ArraySchema().items(new StringSchema()).description("Audit action codes"));
        schemas.put("AuditActionListApiResponse", caseResponseEnvelope("Audit action codes, sorted",
                "#/components/schemas/AuditActionList"));
        schemas.put("AdminUserApiResponse", caseResponseEnvelope("The updated user",
                "#/components/schemas/AdminUserResponse"));
        schemas.put("RetentionPreviewResponse", new ObjectSchema()
                .addProperties("mode", new StringSchema()._enum(List.of("OFF", "DRY_RUN", "DELETE")))
                .addProperties("cutoffs", new ObjectSchema()
                        .addProperties("resolvedBefore", new StringSchema().format("date-time"))
                        .addProperties("takenDownBefore", new StringSchema().format("date-time"))
                        .addProperties("rejectedBefore", new StringSchema().format("date-time")))
                .addProperties("totals", new ObjectSchema()
                        .addProperties("RESOLVED", new IntegerSchema())
                        .addProperties("TAKEN_DOWN", new IntegerSchema())
                        .addProperties("REJECTED", new IntegerSchema()))
                .addProperties("cases", new ArraySchema().items(new ObjectSchema()
                        .addProperties("caseId", new IntegerSchema().format("int64"))
                        .addProperties("reason", new StringSchema()._enum(List.of("RESOLVED", "TAKEN_DOWN", "REJECTED")))
                        .addProperties("dueSince", new StringSchema().format("date-time"))
                        .addProperties("hasDetails", new BooleanSchema())
                        .addProperties("reportFiles", new IntegerSchema())))
                .addProperties("pendingObjectRemovals", new IntegerSchema())
                .required(List.of("mode", "cutoffs", "totals", "cases", "pendingObjectRemovals")));
        schemas.put("RetentionPreviewApiResponse", caseResponseEnvelope("What the next retention run would clean",
                "#/components/schemas/RetentionPreviewResponse"));
        schemas.put("ChangeRoleRequest", new ObjectSchema()
                .addProperties("role", new StringSchema()._enum(List.of("REGISTERED_USER", "MODERATOR")))
                .required(List.of("role")));
        schemas.put("UnreadCountResponse", new ObjectSchema()
                .addProperties("unreadCount", new IntegerSchema().format("int64")).required(List.of("unreadCount")));
        schemas.put("UnreadCountApiResponse", caseResponseEnvelope("Unread notification count",
                "#/components/schemas/UnreadCountResponse"));
        schemas.put("PublicCaseApiResponse", caseResponseEnvelope("Public case detail",
                "#/components/schemas/PublicCaseResponse"));
        schemas.put("ReporterCaseResponse", reporterCaseResponseSchema());
        schemas.put("ReporterCaseApiResponse", caseResponseEnvelope("Reporter-owned case detail",
                "#/components/schemas/ReporterCaseResponse"));
        schemas.put("ReporterCaseSummaryResponse", reporterCaseSummarySchema());
        schemas.put("ReporterCasePageResponse", reporterCasePageSchema());
        schemas.put("ReporterCaseListResponse", caseResponseEnvelope("Reporter-owned case page",
                "#/components/schemas/ReporterCasePageResponse"));
        schemas.put("CaseLifecycleResponse", caseLifecycleResponseSchema());
        schemas.put("CaseLifecycleApiResponse", caseResponseEnvelope("Case lifecycle mutation result",
                "#/components/schemas/CaseLifecycleResponse"));
        schemas.put("CaseEditResponse", caseEditSchema());
        schemas.put("CaseEditSummaryResponse", new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema().description("The approved name."))
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("region", new StringSchema())
                .addProperties("submittedAt", new StringSchema().format("date-time")));
        schemas.put("CaseEditPageResponse", new ObjectSchema()
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/CaseEditSummaryResponse")))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema()));
        schemas.put("CaseEditListResponse", caseResponseEnvelope("Waiting case edits",
                "#/components/schemas/CaseEditPageResponse"));
        return schemas;
    }

    private Schema lifecycleStatusRequestSchema() {
        return new ObjectSchema().required(List.of("expectedCaseVersion", "caseStatus"))
                .addProperties("expectedCaseVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO))
                .addProperties("caseStatus", new StringSchema()
                        ._enum(List.of("MISSING", "FOUND_SAFE", "FOUND_DECEASED", "CLOSED")));
    }

    private Schema closingStatementRequestSchema() {
        return new ObjectSchema().required(List.of("expectedCaseVersion", "closingStatement"))
                .addProperties("expectedCaseVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO))
                .addProperties("closingStatement", new StringSchema().maxLength(2000)
                        .description("Unicode-stripped, non-blank public statement."));
    }

    private Schema takeDownRequestSchema() {
        return new ObjectSchema().required(List.of("expectedCaseVersion", "reason"))
                .addProperties("expectedCaseVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO))
                .addProperties("reason", new StringSchema().maxLength(2000));
    }

    private Schema restoreRequestSchema() {
        return new ObjectSchema().required(List.of("expectedCaseVersion"))
                .addProperties("expectedCaseVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO));
    }

    private Schema caseLifecycleResponseSchema() {
        return new ObjectSchema().required(List.of("caseId", "caseVersion", "reviewStatus", "caseStatus", "occurredAt"))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("caseVersion", new IntegerSchema().format("int64"))
                .addProperties("reviewStatus", new StringSchema())
                .addProperties("caseStatus", new StringSchema())
                .addProperties("closingStatement", nullableString())
                .addProperties("resolvedAt", nullableString().format("date-time"))
                .addProperties("closedAt", nullableString().format("date-time"))
                .addProperties("occurredAt", new StringSchema().format("date-time"));
    }

    private Schema caseEditSchema() {
        return new ObjectSchema()
                .description("A reporter's change to their approved case. Never shown publicly until accepted.")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("status", new StringSchema()._enum(List.of("PENDING", "APPROVED", "REJECTED")))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("gender", new StringSchema())
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .addProperties("region", new StringSchema())
                .addProperties("lastSeenLocation", new StringSchema())
                .addProperties("physicalDescription", new StringSchema())
                .addProperties("clothing", new StringSchema())
                .addProperties("circumstances", new StringSchema())
                .addProperties("publicContactNumber", new StringSchema())
                .addProperties("additionalContactNumbers", new ArraySchema().maxItems(2)
                        .items(new StringSchema().minLength(1).maxLength(32)))
                .addProperties("photoIds", new ArraySchema().items(new IntegerSchema().format("int64"))
                        .description("Every photo the case should have, new uploads included."))
                .addProperties("note", nullableString().description("Why it was not accepted"))
                .addProperties("submittedAt", new StringSchema().format("date-time"))
                .addProperties("version", new IntegerSchema().format("int64")
                        .description("Send as expectedEditVersion when deciding."));
    }


    private Schema publicCaseResponseSchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("gender", new StringSchema())
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .addProperties("region", new StringSchema())
                .addProperties("lastSeenLocation", nullableString())
                .addProperties("physicalDescription", nullableString())
                .addProperties("clothing", nullableString())
                .addProperties("circumstances", nullableString())
                .addProperties("caseStatus", new StringSchema())
                .addProperties("closingStatement", nullableString())
                .addProperties("publicContactNumber", nullableString())
                .addProperties("additionalContactNumbers", new ArraySchema().maxItems(2)
                        .items(new StringSchema().minLength(1).maxLength(32)))
                .addProperties("approvedAt", new StringSchema().format("date-time"))
                .addProperties("resolvedAt", nullableString().format("date-time"))
                .addProperties("presentation", new StringSchema()._enum(List.of("STANDARD", "DECEASED_NOTICE")))
                .addProperties("photoIds", new ArraySchema().items(new IntegerSchema().format("int64"))
                        .description("Public photo file IDs, oldest first. Fetch each from "
                                + "/api/public/cases/{caseId}/photos/{fileId}."))
                .addProperties("viewCount", new IntegerSchema().format("int64")
                        .description("How often the case page was opened."));
    }

    private Schema reporterCaseResponseSchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("gender", new StringSchema())
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .addProperties("region", new StringSchema())
                .addProperties("lastSeenLocation", nullableString())
                .addProperties("physicalDescription", nullableString())
                .addProperties("clothing", nullableString())
                .addProperties("circumstances", nullableString())
                .addProperties("publicContactNumber", nullableString())
                .addProperties("additionalContactNumbers", new ArraySchema().maxItems(2)
                        .items(new StringSchema().minLength(1).maxLength(32)))
                .addProperties("reviewStatus", new StringSchema())
                .addProperties("caseStatus", nullableString())
                .addProperties("closingStatement", nullableString())
                .addProperties("submittedAt", new StringSchema().format("date-time"))
                .addProperties("approvedAt", nullableString().format("date-time"))
                .addProperties("sensitiveDetails", nullableRef("#/components/schemas/SensitiveDetailsResponse"))
                .addProperties("version", new IntegerSchema().format("int64"))
                .addProperties("resolvedAt", nullableString().format("date-time"))
                .addProperties("closedAt", nullableString().format("date-time"))
                .addProperties("photoIds", new ArraySchema().items(new IntegerSchema().format("int64"))
                        .description("Photos on the case, oldest first."))
                .addProperties("edit", nullableRef("#/components/schemas/CaseEditResponse")
                        .description("The latest change to the approved case, while it waits or if it was not "
                                + "accepted; otherwise null."));
    }

    /** An Instant, written with an offset: stays an RFC 3339 date-time (see {@link SchemaDialectDocumentation}). */
    private Schema withOffset(Schema schema) {
        schema.addExtension(SchemaDialectDocumentation.WITH_OFFSET, true);
        return schema;
    }

    private Schema nullableString() {
        return new JsonSchema().types(new LinkedHashSet<>(List.of("string", "null")));
    }

    private Schema nullableRef(String reference) {
        return new JsonSchema().anyOf(List.of(
                new JsonSchema().$ref(reference),
                new JsonSchema().types(new LinkedHashSet<>(List.of("null")))));
    }

    private Schema publicUserSchema() {
        return new ObjectSchema()
                .description("Pseudonymous author: display name, avatar seed and verification badge only.")
                .addProperties("displayName", new StringSchema())
                .addProperties("avatarSeed", new StringSchema().format("uuid"))
                .addProperties("verified", new BooleanSchema())
                .addProperties("badgeType", nullableString()
                        .description("POLICE, NGO or SUBJECT_MATTER_EXPERT; null when not verified"))
                .required(List.of("displayName", "avatarSeed", "verified"));
    }

    private Schema commentSchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("parentCommentId", new JsonSchema().types(new LinkedHashSet<>(List.of("integer", "null")))
                        .format("int64").description("Null for a top-level comment"))
                .addProperties("author", nullableRef("#/components/schemas/PublicUserResponse")
                        .description("Null when the comment was removed or its author deleted it"))
                .addProperties("caseAuthor", new BooleanSchema()
                        .description("The comment's author reported this case; false once removed or deleted"))
                .addProperties("body", nullableString()
                        .description("Null when the comment was removed or its author deleted it"))
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .addProperties("replyCount", new IntegerSchema().format("int64")
                        .description("Direct replies, not all descendants"))
                .addProperties("deleted", new BooleanSchema().description("The author deleted this comment"))
                .addProperties("removed", new BooleanSchema()
                        .description("A moderator removed this comment; takes precedence over deleted"))
                .required(List.of("id", "parentCommentId", "author", "caseAuthor", "body", "createdAt", "replyCount", "deleted",
                        "removed"));
    }

    private Schema inAppNotificationSchema() {
        return new ObjectSchema()
                .description("Ids only; load the case or comment for details.")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("type", new StringSchema()._enum(List.of("NEW_COMMENT", "COMMENT_REPLY", "CASE_STATUS_CHANGED",
                        "COMMENT_REMOVED", "NEW_SIGHTING", "SIGHTING_VERDICT_CHANGED", "SIGHTING_CHECKED",
                        "CASE_EDIT_APPROVED", "CASE_EDIT_REJECTED")))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("commentId", new JsonSchema().types(new LinkedHashSet<>(List.of("integer", "null")))
                        .format("int64").description("Set for NEW_COMMENT and COMMENT_REPLY only"))
                .addProperties("caseStatus", nullableString()
                        .description("The new status, set for CASE_STATUS_CHANGED only"))
                .addProperties("read", new BooleanSchema())
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .required(List.of("id", "type", "caseId", "commentId", "caseStatus", "read", "createdAt"));
    }

    private Schema cursorSchema(String itemReference) {
        return new ObjectSchema()
                .addProperties("content", new ArraySchema().items(new Schema<>().$ref(itemReference)))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("hasNext", new BooleanSchema())
                .addProperties("nextCursor", nullableString());
    }

    private Schema publicCaseCursorSchema() {
        return new ObjectSchema()
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/PublicCaseSummaryResponse")))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("hasNext", new BooleanSchema())
                .addProperties("nextCursor", nullableString());
    }

    private Schema publicCaseSummaryList() {
        return new ArraySchema().items(new Schema<>().$ref("#/components/schemas/PublicCaseSummaryResponse"));
    }

    private Schema caseFeatureSchema() {
        return new ObjectSchema()
                .description("A case's current home page feature; the reason is internal")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("reason", new StringSchema())
                .addProperties("featuredBy", new IntegerSchema().format("int64"))
                .addProperties("featuredAt", new StringSchema().format("date-time")
                        .description("When the case was first featured; renewals keep it"))
                .addProperties("expiresAt", new StringSchema().format("date-time"))
                .required(List.of("id", "reason", "featuredBy", "featuredAt", "expiresAt"));
    }

    private static Schema<?> regionSchema() {
        // Literal on purpose: shared must not depend on a feature module.
        return new StringSchema()._enum(List.of("AHAFO", "ASHANTI", "BONO", "BONO_EAST", "CENTRAL", "EASTERN",
                "GREATER_ACCRA", "NORTH_EAST", "NORTHERN", "OTI", "SAVANNAH", "UPPER_EAST", "UPPER_WEST", "VOLTA",
                "WESTERN", "WESTERN_NORTH"));
    }

    private Schema publicCaseSummarySchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("gender", new StringSchema()._enum(List.of("MALE", "FEMALE", "UNKNOWN")))
                .addProperties("region", new StringSchema()._enum(List.of("AHAFO", "ASHANTI", "BONO", "BONO_EAST",
                        "CENTRAL", "EASTERN", "GREATER_ACCRA", "NORTH_EAST", "NORTHERN", "OTI", "SAVANNAH",
                        "UPPER_EAST", "UPPER_WEST", "VOLTA", "WESTERN", "WESTERN_NORTH")))
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .addProperties("caseStatus", new StringSchema()._enum(List.of("MISSING", "FOUND_SAFE",
                        "FOUND_DECEASED", "CLOSED")))
                .addProperties("presentation", new StringSchema()._enum(List.of("STANDARD", "DECEASED_NOTICE")))
                .addProperties("approvedAt", nullableString().format("date-time"))
                .addProperties("resolvedAt", nullableString().format("date-time"))
                .addProperties("thumbnailPhotoId", new JsonSchema().types(new LinkedHashSet<>(List.of("integer", "null")))
                        .format("int64"))
                .addProperties("viewCount", new IntegerSchema().format("int64")
                        .description("How often the case page was opened."));
    }

    private Schema adminCaseSummarySchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("region", new StringSchema())
                .addProperties("reviewStatus", new StringSchema()._enum(List.of("SUBMITTED", "UNDER_REVIEW")))
                .addProperties("priorityMinor", new BooleanSchema())
                .addProperties("duplicateFlag", new BooleanSchema())
                .addProperties("submittedAt", new StringSchema().format("date-time"));
    }

    private Schema reporterCaseSummarySchema() {
        return new ObjectSchema()
                .description("Reporter-owned list summary; no sensitive details or admin-only flags.")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("fullName", new StringSchema())
                .addProperties("reviewStatus", new StringSchema()
                        ._enum(List.of("SUBMITTED", "UNDER_REVIEW", "APPROVED", "REJECTED", "TAKEN_DOWN")))
                .addProperties("caseStatus", nullableString())
                .addProperties("submittedAt", new StringSchema().format("date-time"));
    }

    private Schema reporterCasePageSchema() {
        return new ObjectSchema()
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/ReporterCaseSummaryResponse")))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema());
    }

    private Schema reviewQueuePageSchema() {
        return new ObjectSchema()
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/AdminCaseSummaryResponse")))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema());
    }

    private Schema reviewEvidenceSchema() {
        return new ObjectSchema()
                .description("File metadata only. When accessAvailable is true, request a download link from "
                        + "/api/v1/admin/review/cases/{id}/files/{fileId}/url. No URL or storage key is returned.")
                .addProperties("file", new Schema<>().$ref("#/components/schemas/CaseFileMetadataResponse"))
                .addProperties("accessAvailable", new BooleanSchema());
    }

    private Schema duplicateMatchSchema() {
        return new ObjectSchema()
                .addProperties("matchedCaseId", new IntegerSchema().format("int64"))
                .addProperties("confidence", new IntegerSchema().format("int32"))
                .addProperties("nameSimilarity", new IntegerSchema().format("int32")
                        .description("Per mille."))
                .addProperties("dayDifference", new IntegerSchema().format("int32"))
                .addProperties("reasons", new ArraySchema().items(new StringSchema()))
                .addProperties("algorithmVersion", new StringSchema())
                .addProperties("detectedAt", new StringSchema().format("date-time"));
    }

    private Schema reviewHistorySchema() {
        return new ObjectSchema()
                .description("A past decision. Notes are admin-only.")
                .addProperties("reviewId", new IntegerSchema().format("int64"))
                .addProperties("decision", new StringSchema()._enum(List.of("APPROVED", "REJECTED")))
                .addProperties("reviewerId", new IntegerSchema().format("int64"))
                .addProperties("reviewSource", new StringSchema())
                .addProperties("reviewNotes", new StringSchema().nullable(true))
                .addProperties("decidedAt", new StringSchema().format("date-time"));
    }

    private Schema reviewCaseDetailSchema() {
        Schema caseDetails = new ObjectSchema()
                .description("Admin projection. Files are listed once, as evidence; there is no files property.")
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("reporterId", new IntegerSchema().format("int64"))
                .addProperties("reporterAccountEmail", new StringSchema())
                .addProperties("fullName", new StringSchema())
                .addProperties("age", new IntegerSchema().format("int32"))
                .addProperties("gender", new StringSchema())
                .addProperties("lastSeenDate", new StringSchema().format("date"))
                .addProperties("region", new StringSchema())
                .addProperties("lastSeenLocation", new StringSchema())
                .addProperties("physicalDescription", new StringSchema())
                .addProperties("clothing", new StringSchema())
                .addProperties("circumstances", new StringSchema())
                .addProperties("publicContactNumber", new StringSchema())
                .addProperties("additionalContactNumbers", new ArraySchema().maxItems(2)
                        .items(new StringSchema().minLength(1).maxLength(32)))
                .addProperties("reviewStatus", new StringSchema())
                .addProperties("caseStatus", nullableString())
                .addProperties("closingStatement", nullableString())
                .addProperties("priorityMinor", new BooleanSchema())
                .addProperties("duplicateFlag", new BooleanSchema())
                .addProperties("version", new IntegerSchema().format("int64")
                        .description("Send as expectedCaseVersion when deciding."))
                .addProperties("submittedAt", new StringSchema().format("date-time"))
                .addProperties("approvedAt", nullableString().format("date-time"))
                .addProperties("resolvedAt", nullableString().format("date-time"))
                .addProperties("closedAt", nullableString().format("date-time"))
                .addProperties("takedownReason", nullableString())
                .addProperties("takenDownBy", new JsonSchema().types(new LinkedHashSet<>(List.of("integer", "null")))
                        .format("int64"))
                .addProperties("takenDownAt", nullableString().format("date-time"))
                .addProperties("feature", nullableRef("#/components/schemas/CaseFeatureResponse")
                        .description("The current home page feature, or null"))
                .addProperties("sensitiveDetails", new ObjectSchema().nullable(true))
                .addProperties("consents", new ArraySchema().items(new ObjectSchema()));
        return new ObjectSchema()
                .addProperties("caseDetails", caseDetails)
                .addProperties("evidence", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/ReviewEvidenceResponse")))
                .addProperties("duplicateMatches", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/DuplicateMatchResponse")))
                .addProperties("reviewHistory", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/CaseReviewHistoryResponse")))
                .addProperties("pendingEdit", nullableRef("#/components/schemas/CaseEditResponse"));
    }

    private Schema reviewDecisionSchema() {
        return new ObjectSchema()
                .addProperties("reviewId", new IntegerSchema().format("int64"))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("reviewStatus", new StringSchema()._enum(List.of("APPROVED", "REJECTED")))
                .addProperties("caseVersion", new IntegerSchema().format("int64"))
                .addProperties("reviewerId", new IntegerSchema().format("int64"))
                .addProperties("reviewNotes", new StringSchema().nullable(true))
                .addProperties("decidedAt", new StringSchema().format("date-time"));
    }

    private Schema caseFileUploadRequestSchema() {
        return new ObjectSchema()
                .description("Upload one file before submission. Reports and verification evidence accept PDF, JPEG or PNG and "
                        + "stay private; photos and sighting photos accept JPEG or PNG; sighting photos stay private. The maximum file size is 10 MB.")
                .required(List.of("file", "purpose"))
                .addProperties("file", new StringSchema().format("binary"))
                .addProperties("purpose", new StringSchema()._enum(List.of("REPORT", "PHOTO", "SIGHTING_PHOTO",
                        "VERIFICATION_EVIDENCE")))
                .addProperties("sha256", new StringSchema()
                        .description("Optional SHA-256 checksum checked against the uploaded content."));
    }

    private Schema caseFileMetadataResponseSchema() {
        return new ObjectSchema()
                .description("Safe file metadata; storage keys and checksums are never returned.")
                .required(List.of("id", "purpose", "visibility", "contentType", "sizeBytes", "uploadedAt"))
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("purpose", new StringSchema()._enum(List.of("REPORT", "PHOTO", "SIGHTING_PHOTO",
                        "VERIFICATION_EVIDENCE")))
                .addProperties("visibility", new StringSchema()._enum(List.of("PRIVATE", "PUBLIC")))
                .addProperties("contentType", new StringSchema())
                .addProperties("sizeBytes", new IntegerSchema().format("int64"))
                .addProperties("uploadedAt", new StringSchema().format("date-time"));
    }

    private Schema caseSubmissionRequestSchema() {
        return new ObjectSchema()
                .description("Public case details, private sensitive details, explicit consent and owned upload ids. "
                        + "File ids must be distinct across both slots and match the slot's REPORT or PHOTO purpose.")
                .required(List.of("fullName", "age", "gender", "lastSeenDate", "region", "lastSeenLocation",
                        "physicalDescription", "clothing", "circumstances", "publicContactNumber",
                        "sensitiveDetails", "consent", "reportFileIds"))
                .addProperties("fullName", new StringSchema().minLength(1).maxLength(255))
                .addProperties("age", new IntegerSchema().format("int32")
                        .minimum(BigDecimal.ZERO).maximum(BigDecimal.valueOf(130))
                        .description("Age at disappearance. Cases under 18 receive minor priority at submission."))
                .addProperties("gender", new StringSchema()._enum(List.of("MALE", "FEMALE", "UNKNOWN")))
                .addProperties("lastSeenDate", new StringSchema().format("date")
                        .description("From 1900-01-01 through today's date in the server's UTC clock, inclusive."))
                .addProperties("region", new StringSchema()._enum(List.of("AHAFO", "ASHANTI", "BONO", "BONO_EAST",
                        "CENTRAL", "EASTERN", "GREATER_ACCRA", "NORTH_EAST", "NORTHERN", "OTI", "SAVANNAH",
                        "UPPER_EAST", "UPPER_WEST", "VOLTA", "WESTERN", "WESTERN_NORTH")))
                .addProperties("lastSeenLocation", new StringSchema().minLength(1).maxLength(500))
                .addProperties("physicalDescription", new StringSchema().minLength(1))
                .addProperties("clothing", new StringSchema().minLength(1))
                .addProperties("circumstances", new StringSchema().minLength(1))
                .addProperties("publicContactNumber", new StringSchema().minLength(1).maxLength(32))
                .addProperties("additionalContactNumbers", new ArraySchema().maxItems(2)
                        .items(new StringSchema().minLength(1).maxLength(32)))
                .addProperties("sensitiveDetails", new Schema<>().$ref("#/components/schemas/SensitiveDetailsInput"))
                .addProperties("consent", new Schema<>().$ref("#/components/schemas/ConsentInput"))
                .addProperties("reportFileIds", new ArraySchema().minItems(1)
                        .items(new IntegerSchema().format("int64").minimum(BigDecimal.ONE)))
                .addProperties("photoFileIds", new ArraySchema().maxItems(5)
                        .items(new IntegerSchema().format("int64").minimum(BigDecimal.ONE)));
    }

    private Schema sensitiveDetailsInputSchema() {
        return new ObjectSchema()
                .description("Private sensitive details, excluded from public responses.")
                .required(List.of("reporterRelationship"))
                .addProperties("reporterRelationship", new StringSchema().minLength(1).maxLength(100))
                .addProperties("medicalConditions", new StringSchema())
                .addProperties("knownAssociates", new StringSchema())
                .addProperties("vehicleInfo", new StringSchema())
                .addProperties("socialMediaHandles", new StringSchema());
    }

    private Schema consentInputSchema() {
        return new ObjectSchema()
                .description("Explicit consent to sensitive-data collection. The server stores the authenticated "
                        + "user, current policy version, source and acceptance time.")
                .required(List.of("accepted", "version", "source"))
                .addProperties("accepted", new BooleanSchema()._enum(List.of(true)))
                .addProperties("version", new StringSchema().minLength(1).maxLength(32)
                        .description("Must match lastseen.consent.sensitive-data-version; an outdated version returns 400."))
                .addProperties("source", new StringSchema()._enum(List.of("WEB", "MOBILE", "API")));
    }

    private Schema caseSubmissionResponseSchema() {
        return new ObjectSchema()
                .description("Submission confirmation containing only the numeric case reference, review status and time.")
                .required(List.of("caseId", "reviewStatus", "submittedAt"))
                .addProperties("caseId", new IntegerSchema().format("int64"))
                .addProperties("reviewStatus", new StringSchema()._enum(List.of("SUBMITTED")))
                .addProperties("submittedAt", new StringSchema().format("date-time"));
    }

    private Schema loginResponseSchema() {
        return new ObjectSchema()
                .description("Identity and 30-day bearer token returned by a successful login.")
                .addProperties("displayName", new StringSchema())
                .addProperties("email", new StringSchema().format("email"))
                .addProperties("role", new StringSchema()._enum(List.of("REGISTERED_USER", "MODERATOR", "SUPER_ADMIN")))
                .addProperties("token", new StringSchema().description("JWT access token for the bearerAuth scheme."))
                .required(List.of("displayName", "email", "role", "token"));
    }

    private Schema genericResponseMessageSchema() {
        return new ObjectSchema().addProperties("message", new StringSchema());
    }

    private Schema caseResponseEnvelope(String description, String dataReference) {
        return new ObjectSchema().description(description)
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new Schema<>().$ref(dataReference))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Schema problemDetailSchema() {
        return new ObjectSchema()
                .description("RFC 9457 problem details returned for every API error (content type "
                        + "application/problem+json). Branch on `code`, not on `title` or `detail`.")
                .addProperties("type", new StringSchema().format("uri")
                        .description("urn:lastseen:problem:<code in kebab case>"))
                .addProperties("title", new StringSchema())
                .addProperties("status", new IntegerSchema().format("int32"))
                .addProperties("detail", new StringSchema().description("Human-readable; safe to show to the user."))
                .addProperties("instance", new StringSchema().format("uri-reference")
                        .description("The request path."))
                .addProperties("code", new StringSchema().description("Stable machine-readable error code: "
                        + "VALIDATION_FAILED, INVALID_REQUEST, MALFORMED_REQUEST, UNAUTHORIZED, FORBIDDEN, "
                        + "RESOURCE_NOT_FOUND, METHOD_NOT_ALLOWED, CONFLICT, PAYLOAD_TOO_LARGE, UNSUPPORTED_MEDIA_TYPE, "
                        + "RATE_LIMIT_EXCEEDED, "
                        + "RATE_LIMIT_UNAVAILABLE, FILE_ACCESS_UNAVAILABLE or INTERNAL_ERROR. New codes may be added."))
                .addProperties("correlationId", new StringSchema()
                        .description("Matches the X-Correlation-ID response header; quote it in support requests."))
                .addProperties("errors", new ObjectSchema()
                        // ApiErrorDocumentation types the values: springdoc's plain-Jackson copy of this bean
                        // cannot read a schema-valued additionalProperties.
                        .description("Only on VALIDATION_FAILED: field name to its messages."))
                .required(new ArrayList<>(List.of("type", "title", "status", "detail", "instance", "code",
                        "correlationId")));
    }

    private Schema apiResponseSchema() {
        return new ObjectSchema()
                .description("Standard successful LastSeen response envelope.")
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new Schema<>().$ref("#/components/schemas/PagedResponse"))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Schema pagedResponseSchema() {
        return new ObjectSchema()
                .description("Page metadata and content returned by list endpoints.")
                .addProperties("content", new ArraySchema().items(new ObjectSchema()))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema());
    }

    private Schema userResponseSchema() {
        return new ObjectSchema()
                .description("User projection returned by the current user listing endpoint.")
                .addProperties("displayName", new StringSchema())
                .addProperties("avatarSeed", new StringSchema().format("uuid"))
                .addProperties("email", new StringSchema().format("email"))
                .addProperties("role", new StringSchema())
                .addProperties("accountStatus", new StringSchema())
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .addProperties("verified", new BooleanSchema())
                .addProperties("badgeType", new StringSchema().nullable(true));
    }

    private Schema userPageResponseSchema() {
        return new ObjectSchema()
                .description("Concrete page shape returned by the current user listing endpoint.")
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/UserResponse")))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema());
    }

    private Schema userListResponseSchema() {
        return new ObjectSchema()
                .description("Concrete response envelope returned by the current user listing endpoint.")
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new Schema<>().$ref("#/components/schemas/UserPageResponse"))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Schema healthResponseSchema() {
        return new ObjectSchema()
                .description("Spring Boot health probe response.")
                .addProperties("status", new StringSchema())
                .addProperties("components", new ObjectSchema());
    }

    private Schema verificationRequestResponseSchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("verificationType", new StringSchema())
                .addProperties("evidenceReference", nullableString()
                        .description("Written evidence, on older requests and direct grants."))
                .addProperties("evidenceContentType", nullableString()
                        .description("Type of the uploaded evidence file; null when the evidence is written."))
                .addProperties("status", new StringSchema())
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .addProperties("reviewedAt", new StringSchema().format("date-time").nullable(true));
    }

    private Schema adminVerificationRequestResponseSchema() {
        return new ObjectSchema()
                .addProperties("id", new IntegerSchema().format("int64"))
                .addProperties("userId", new IntegerSchema().format("int64"))
                .addProperties("displayName", new StringSchema())
                .addProperties("verificationType", new StringSchema())
                .addProperties("evidenceReference", nullableString()
                        .description("Written evidence, on older requests and direct grants."))
                .addProperties("evidenceContentType", nullableString()
                        .description("Type of the uploaded evidence file; null when the evidence is written."))
                .addProperties("status", new StringSchema())
                .addProperties("reviewNotes", new StringSchema().nullable(true))
                .addProperties("createdAt", new StringSchema().format("date-time"))
                .addProperties("reviewedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("revokedAt", new StringSchema().format("date-time").nullable(true))
                .addProperties("revocationNotes", new StringSchema().nullable(true));
    }

    private Schema verificationRequestListResponseSchema() {
        return new ObjectSchema()
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/VerificationRequestResponse")))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Schema adminVerificationPageResponseSchema() {
        return new ObjectSchema()
                .addProperties("content", new ArraySchema().items(
                        new Schema<>().$ref("#/components/schemas/AdminVerificationRequestResponse")))
                .addProperties("page", new IntegerSchema().format("int32"))
                .addProperties("size", new IntegerSchema().format("int32"))
                .addProperties("totalElements", new IntegerSchema().format("int64"))
                .addProperties("totalPages", new IntegerSchema().format("int32"))
                .addProperties("last", new BooleanSchema());
    }

    private Schema adminVerificationListResponseSchema() {
        return new ObjectSchema()
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new Schema<>().$ref("#/components/schemas/AdminVerificationPageResponse"))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Schema adminVerificationDecisionResponseSchema() {
        return new ObjectSchema()
                .addProperties("success", new BooleanSchema())
                .addProperties("message", new StringSchema())
                .addProperties("data", new Schema<>().$ref("#/components/schemas/AdminVerificationRequestResponse"))
                .addProperties("errors", new ObjectSchema().nullable(true));
    }

    private Paths contractPaths() {
        return new Paths()
                .addPathItem("/actuator/health/liveness", healthPath("liveness",
                        "Liveness probe", "Returns the current liveness status."))
                .addPathItem("/actuator/health/readiness", healthPath("readiness",
                        "Readiness probe", "Returns the current readiness status, including database health."))
                .addPathItem("/api/user/case-files", new PathItem().post(caseFileUploadOperation()))
                .addPathItem("/api/user/cases", new PathItem().get(reporterCaseListOperation())
                        .post(caseSubmissionOperation()))
                .addPathItem("/api/user/cases/{id}", new PathItem().get(reporterCaseDetailOperation()))
                .addPathItem("/api/user/cases/{id}/status", new PathItem().patch(caseLifecycleOperation(
                        "Change a case outcome", "UpdateCaseStatusRequest", "Change case outcome")))
                .addPathItem("/api/user/cases/{id}/closing-statement", new PathItem().put(caseLifecycleOperation(
                        "Set a closing statement", "SetClosingStatementRequest", "Set closing statement")))
                .addPathItem("/api/v1/admin/cases/{id}/status", new PathItem().patch(adminCaseLifecycleOperation(
                        "Correct a case outcome", "UpdateCaseStatusRequest", "Correct case outcome")))
                .addPathItem("/api/v1/admin/cases/{id}/closing-statement", new PathItem().put(
                        adminCaseLifecycleOperation("Set a closing statement", "SetClosingStatementRequest",
                                "Set closing statement")))
                .addPathItem("/api/v1/admin/cases/{id}/takedown", new PathItem().post(
                        adminCaseLifecycleOperation("Take down an approved case", "TakeDownCaseRequest",
                                "Hide an approved case while preserving its outcome and lifecycle data")))
                .addPathItem("/api/v1/admin/cases/{id}/restore", new PathItem().post(
                        adminCaseLifecycleOperation("Restore a taken-down case", "RestoreCaseRequest",
                                "Restore a taken-down case without changing its outcome or takedown details")))
                .addPathItem("/api/public/cases", new PathItem().get(publicCaseListOperation()))
                .addPathItem("/api/public/cases/{caseId}", new PathItem().get(publicCaseDetailOperation()));
    }

    private Operation reporterCaseDetailOperation() {
        return new Operation().tags(List.of("Case Submission"))
                .summary("Get a reporter case")
                .description("Returns the authenticated reporter's case detail and current case version. Foreign and "
                        + "unknown cases both return 404.")
                .security(List.of(new SecurityRequirement().addList("bearerAuth")))
                .parameters(List.of(new Parameter().name("id").in("path").required(true)
                        .description("Case identifier.").schema(new IntegerSchema().format("int64"))))
                .responses(new ApiResponses()
                        .addApiResponse("200", jsonResponse("Reporter case detail",
                                "#/components/schemas/ReporterCaseApiResponse"))
                        .addApiResponse("401", caseProblemResponse("Authentication required"))
                        .addApiResponse("403", caseProblemResponse("Registered-user role required"))
                        .addApiResponse("404", caseProblemResponse("Unknown or foreign case")));
    }

    private Operation publicCaseDetailOperation() {
        return new Operation().tags(List.of("Public Cases"))
                .summary("Get public case")
                .description("Returns an approved case's public fields; no authentication is required. Pending, "
                        + "rejected, taken-down and unknown cases all return the same 404. Deceased cases use the "
                        + "DECEASED_NOTICE presentation and omit location, descriptions and the contact number.")
                .security(List.of())
                .parameters(List.of(caseIdParameter()))
                .responses(new ApiResponses()
                        .addApiResponse("200", jsonResponse("Public case detail",
                                "#/components/schemas/PublicCaseApiResponse"))
                        .addApiResponse("404", caseProblemResponse("Unknown or non-public case")));
    }

    private Operation publicCaseListOperation() {
        return new Operation().tags(List.of("Public Cases"))
                .summary("List public cases")
                .description("Returns approved public case summaries ordered by approval time descending, then case "
                        + "id descending; client sort parameters are ignored. Name searches call Java String.trim "
                        + "(removing leading and trailing characters at or below U+0020) and perform a case-insensitive "
                        + "literal substring match; names must contain 3–100 UTF-16 code units after trimming. "
                        + "Status values may be repeated to form a union; an "
                        + "explicitly empty status value is invalid, while an omitted status filter includes all "
                        + "outcomes. Date filters are inclusive calendar dates in UTC, and all dates must be between "
                        + "0001-01-01 and 9999-12-31. Results use a forward-only opaque cursor. Repeat the same "
                        + "filters with nextCursor to continue; new approvals ahead of the cursor do not shift later results.")
                .security(List.of())
                .parameters(List.of(
                        new Parameter().name("name").in("query").required(false)
                                .description("Literal case-name substring. Java String.trim() removes leading and "
                                        + "trailing characters at or below U+0020; the resulting value must be 3–100 "
                                        + "UTF-16 code units.")
                                .schema(new StringSchema()),
                        new Parameter().name("region").in("query").required(false).description("Ghana region.")
                                .schema(new StringSchema()._enum(List.of("AHAFO", "ASHANTI", "BONO", "BONO_EAST",
                                        "CENTRAL", "EASTERN", "GREATER_ACCRA", "NORTH_EAST", "NORTHERN", "OTI",
                                        "SAVANNAH", "UPPER_EAST", "UPPER_WEST", "VOLTA", "WESTERN", "WESTERN_NORTH"))),
                        new Parameter().name("gender").in("query").required(false).description("Gender.")
                                .schema(new StringSchema()._enum(List.of("MALE", "FEMALE", "UNKNOWN"))),
                        new Parameter().name("status").in("query").required(false)
                                .description("One or more case outcomes. Repeat the parameter to form a union; an empty value is invalid.")
                                .style(Parameter.StyleEnum.FORM).explode(true)
                                .schema(new ArraySchema().minItems(1).items(new StringSchema()
                                        ._enum(List.of("MISSING", "FOUND_SAFE", "FOUND_DECEASED", "CLOSED")))),
                        new Parameter().name("ageMin").in("query").required(false).description("Minimum age, inclusive.")
                                .schema(new IntegerSchema().format("int32").minimum(BigDecimal.ZERO).maximum(BigDecimal.valueOf(130))),
                        new Parameter().name("ageMax").in("query").required(false).description("Maximum age, inclusive.")
                                .schema(new IntegerSchema().format("int32").minimum(BigDecimal.ZERO).maximum(BigDecimal.valueOf(130))),
                        publicDateParameter("lastSeenFrom", "Earliest last-seen date, inclusive (UTC)."),
                        publicDateParameter("lastSeenTo", "Latest last-seen date, inclusive (UTC)."),
                        publicDateParameter("approvedFrom", "Earliest approval date, inclusive (UTC)."),
                        publicDateParameter("approvedTo", "Latest approval date, inclusive (UTC)."),
                        new Parameter().name("cursor").in("query").required(false)
                                .description("Opaque forward cursor returned as nextCursor; repeat the same filters.")
                                .schema(new StringSchema().maxLength(128)),
                        new Parameter().name("size").in("query").required(false).description("Page size (1–50).")
                                .schema(new IntegerSchema().format("int32").minimum(BigDecimal.ONE)
                                        .maximum(BigDecimal.valueOf(50))._default(20))))
                .responses(new ApiResponses()
                        .addApiResponse("200", jsonResponse("Public case summary cursor page",
                                "#/components/schemas/PublicCaseListResponse"))
                        .addApiResponse("400", caseProblemResponse("Invalid filters, parameters or cursor"))
                        .addApiResponse("500", caseProblemResponse("Unexpected failure")));
    }

    private Parameter publicDateParameter(String name, String description) {
        return new Parameter().name(name).in("query").required(false)
                .description(description + " Date must be between 0001-01-01 and 9999-12-31.")
                .schema(new StringSchema().format("date"));
    }

    private Schema sensitiveDetailsResponseSchema() {
        return new ObjectSchema()
                .addProperties("reporterRelationship", nullableString())
                .addProperties("medicalConditions", nullableString())
                .addProperties("knownAssociates", nullableString())
                .addProperties("vehicleInfo", nullableString())
                .addProperties("socialMediaHandles", nullableString());
    }

    private Operation caseLifecycleOperation(String summary, String requestSchema, String description) {
        return lifecycleOperation("Case Submission", summary, requestSchema, description, false);
    }

    private Operation adminCaseLifecycleOperation(String summary, String requestSchema, String description) {
        return lifecycleOperation("Administration", summary, requestSchema, description, true);
    }

    private Operation lifecycleOperation(String tag, String summary, String requestSchema, String description,
                                         boolean admin) {
        return new Operation().tags(List.of(tag)).summary(summary)
                .description(description + ". Requires " + (admin ? "moderator or Super Admin" : "registered user")
                        + " authentication. State and expected version are checked under the case lock. Errors use "
                        + "ProblemDetail: 400 invalid body, 401 unauthenticated, 403 role required, 404 unknown or "
                        + "foreign case, 409 invalid state, stale version or transition.")
                .security(List.of(new SecurityRequirement().addList("bearerAuth")))
                .parameters(List.of(new Parameter().name("id").in("path").required(true)
                        .description("Case identifier.").schema(new IntegerSchema().format("int64"))))
                .requestBody(new RequestBody().required(true).content(new Content()
                        .addMediaType("application/json", new MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/" + requestSchema)))))
                .responses(new ApiResponses()
                        .addApiResponse("200", jsonResponse("Case lifecycle result",
                                "#/components/schemas/CaseLifecycleApiResponse"))
                        .addApiResponse("400", caseProblemResponse("Invalid request"))
                        .addApiResponse("401", caseProblemResponse("Authentication required"))
                        .addApiResponse("403", caseProblemResponse(admin ? "Moderator role required"
                                : "Registered-user role required"))
                        .addApiResponse("404", caseProblemResponse(admin ? "Unknown case"
                                : "Unknown or foreign case"))
                        .addApiResponse("409", caseProblemResponse("Invalid state, stale version or transition"))
                        .addApiResponse("500", caseProblemResponse("Audit failure")));
    }

    private Operation caseFileUploadOperation() {
        return new Operation().tags(List.of("Case Submission"))
                .summary("Upload case evidence")
                .description("Requires a registered-user JWT. Upload a private REPORT or public PHOTO before submitting "
                        + "a case. The per-user limit is 20 successful uploads per 24-hour window; validation-rejected "
                        + "uploads are refunded. Keep the returned file id for its submission slot.")
                .security(List.of(new SecurityRequirement().addList("bearerAuth")))
                .requestBody(new RequestBody().required(true).content(new Content()
                        .addMediaType("multipart/form-data", new MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/CaseFileUploadRequest")))))
                .responses(new ApiResponses()
                        .addApiResponse("201", jsonResponse("File uploaded", "#/components/schemas/CaseFileUploadResponse"))
                        .addApiResponse("400", caseProblemResponse("Missing part, invalid purpose, file content or checksum"))
                        .addApiResponse("401", caseProblemResponse("Authentication required"))
                        .addApiResponse("403", caseProblemResponse("Registered-user authorization required"))
                        .addApiResponse("413", caseProblemResponse("File exceeds the multipart upload limit"))
                        .addApiResponse("429", retryableCaseProblemResponse("Per-user upload quota exhausted"))
                        .addApiResponse("503", retryableCaseProblemResponse("Upload quota store unavailable")));
    }

    private Operation reporterCaseListOperation() {
        return new Operation().tags(List.of("Case Submission"))
                .summary("List my cases")
                .description("Returns the authenticated reporter's own cases across every review outcome, newest "
                        + "submission first. Client sort parameters are ignored; size is clamped to 1–50.")
                .security(List.of(new SecurityRequirement().addList("bearerAuth")))
                .parameters(List.of(
                        new Parameter().name("page").in("query").required(false).description("Zero-based page.")
                                .schema(new IntegerSchema().format("int32").minimum(BigDecimal.ZERO)._default(0)),
                        new Parameter().name("size").in("query").required(false).description("Page size (1–50).")
                                .schema(new IntegerSchema().format("int32").minimum(BigDecimal.ONE)
                                        .maximum(BigDecimal.valueOf(50))._default(20))))
                .responses(new ApiResponses()
                        .addApiResponse("200", jsonResponse("Reporter-owned case page",
                                "#/components/schemas/ReporterCaseListResponse"))
                        .addApiResponse("401", caseProblemResponse("Authentication required"))
                        .addApiResponse("403", caseProblemResponse("Registered-user role required")));
    }

    private Operation caseSubmissionOperation() {
        return new Operation().tags(List.of("Case Submission"))
                .summary("Submit a case for review")
                .description("Requires a registered-user JWT. Atomically records the case as SUBMITTED, sensitive details, "
                        + "current-version consent and owned unattached reports/photos. Duplicates never block submission: "
                        + "CaseSubmittedEvent is published inside the transaction for best-effort AFTER_COMMIT detection. "
                        + "There is no replay; the consumer writes duplicate metadata in REQUIRES_NEW. Minor priority is "
                        + "set immediately from age at disappearance.")
                .security(List.of(new SecurityRequirement().addList("bearerAuth")))
                .requestBody(new RequestBody().required(true).content(new Content()
                        .addMediaType("application/json", new MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/CaseSubmissionRequest")))))
                .responses(new ApiResponses()
                        .addApiResponse("201", jsonResponse("Case submitted", "#/components/schemas/CaseSubmissionApiResponse"))
                        .addApiResponse("400", caseProblemResponse("Invalid fields, missing report or consent, outdated consent "
                                + "version, duplicate ids, wrong file purpose or photo cap exceeded"))
                        .addApiResponse("401", caseProblemResponse("Authentication required"))
                        .addApiResponse("403", caseProblemResponse("Registered-user authorization required"))
                        .addApiResponse("404", caseProblemResponse("A referenced file is missing, deleted or belongs to another user"))
                        .addApiResponse("409", caseProblemResponse("A referenced file is already attached")));
    }

    private io.swagger.v3.oas.models.responses.ApiResponse caseProblemResponse(String description) {
        return new io.swagger.v3.oas.models.responses.ApiResponse().description(description)
                .content(new Content().addMediaType("application/problem+json", new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/ProblemDetail"))));
    }

    private io.swagger.v3.oas.models.responses.ApiResponse retryableCaseProblemResponse(String description) {
        return caseProblemResponse(description).addHeaderObject("Retry-After", new Header()
                .description("Seconds until the request may be retried.")
                .schema(new IntegerSchema().format("int64").minimum(BigDecimal.ONE)));
    }

    private PathItem healthPath(String probe, String summary, String description) {
        return new PathItem().get(new Operation()
                .operationId(probe)
                .tags(List.of("Operations"))
                .summary(summary)
                .description(description)
                .security(List.of())
                .responses(new ApiResponses().addApiResponse("200", jsonResponse(
                        "Health status", "#/components/schemas/HealthResponse"))
                        .addApiResponse("503", jsonResponse(
                                "Status DOWN", "#/components/schemas/HealthResponse"))));
    }

    private Operation publicPlannedOperation(String tag, String summary, String description) {
        return plannedOperation(tag, summary, description).security(List.of());
    }

    private Operation plannedOperation(String tag, String summary, String description) {
        Operation operation = new Operation()
                .tags(List.of(tag))
                .summary(summary)
                .description(description + " " + PLANNED_DESCRIPTION)
                .responses(new ApiResponses().addApiResponse("200", new io.swagger.v3.oas.models.responses.ApiResponse()
                        .description("Contract placeholder only; no runtime response is available.")
                        .content(new Content().addMediaType("application/json", new MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/ApiResponse"))))));
        operation.addExtension("x-lastseen-status", "planned");
        return operation;
    }

    private Parameter caseIdParameter() {
        return new Parameter()
                .name("caseId")
                .in("path")
                .required(true)
                .description("Planned case identifier.")
                .schema(new StringSchema());
    }

    private io.swagger.v3.oas.models.responses.ApiResponse jsonResponse(String description, String schemaReference) {
        return new io.swagger.v3.oas.models.responses.ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/json", new MediaType()
                        .schema(new Schema<>().$ref(schemaReference))));
    }
}
