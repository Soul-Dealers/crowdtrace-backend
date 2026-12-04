package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchService;
import com.souldealers.crowdtracebackend.modules.identity.AdminUserDirectory;
import com.souldealers.crowdtracebackend.modules.identity.RequiresSuperAdmin;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import com.souldealers.crowdtracebackend.shared.CursorResponse;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActorRole;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventSearch;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventSearchQuery;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventView;
import com.souldealers.crowdtracebackend.shared.audit.AuditTargetRef;
import com.souldealers.crowdtracebackend.shared.audit.AuditTargetType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Stream;

/** Read-only search over the audit log. Super Admin only; reading it is not itself audited. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/audit-events")
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class AdminAuditController {
    private static final String SYSTEM = "SYSTEM";
    private static final int DEFAULT_SIZE = 50;

    private final AuditEventSearch search;
    private final AdminUserDirectory directory;
    private final AdminCaseSearchService cases;

    @GetMapping
    @RequiresSuperAdmin
    @Operation(summary = "Search the audit log, newest first",
            description = "Filters combine with AND; action and actorRole repeat. actor is an email "
                    + "(case-insensitive) or SYSTEM. caseId returns a case's whole history: events on the case and "
                    + "on its files. from is inclusive, to exclusive (UTC). targetId needs targetType. Pass "
                    + "nextCursor back as cursor with the same filters; size is 1 to 100.",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/AdminAuditEventListResponse"))))
    public ApiResponse<CursorResponse<AdminAuditEventResponse>> search(
            @RequestParam(required = false) Set<String> action,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) Set<AuditActorRole> actorRole,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) Long targetId,
            @RequestParam(required = false) Long caseId,
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + DEFAULT_SIZE) int size) {
        boolean systemActor = actor != null && SYSTEM.equalsIgnoreCase(actor.strip());
        Long actorId = null;
        if (actor != null && !actor.isBlank() && !systemActor) {
            OptionalLong found = directory.idByEmail(actor);
            if (found.isEmpty()) {
                return ApiResponse.success(new CursorResponse<>(List.of(), Math.clamp(size, 1, 100), false, null),
                        "Audit events retrieved successfully");
            }
            actorId = found.getAsLong();
        }
        List<AuditTargetRef> anyOfTargets = caseId == null ? List.of() : List.of(
                new AuditTargetRef(AuditTargetType.CASE.name(), List.of(caseId)),
                new AuditTargetRef(AuditTargetType.CASE_FILE.name(), cases.fileIdsOf(caseId)));
        AuditEventSearchQuery query = new AuditEventSearchQuery(action, actorId, systemActor, actorRole, targetType,
                targetId, anyOfTargets, id, from, to);
        CursorResponse<AuditEventView> page = search.search(query, cursor, size);
        Map<Long, String> emails = directory.emailsByIds(page.content().stream()
                .flatMap(event -> Stream.of(event.actorId(), userTarget(event)))
                .filter(Objects::nonNull).distinct().toList());
        List<AdminAuditEventResponse> rows = page.content().stream()
                .map(event -> AdminAuditEventResponse.of(event,
                        event.actorId() == null ? null : emails.get(event.actorId()),
                        userTarget(event) == null ? null : emails.get(userTarget(event))))
                .toList();
        return ApiResponse.success(new CursorResponse<>(rows, page.size(), page.hasNext(), page.nextCursor()),
                "Audit events retrieved successfully");
    }

    @GetMapping("/actions")
    @RequiresSuperAdmin
    @Operation(summary = "Every action the audit log can record, for the action filter",
            description = "Super Admin only. The action codes (for example CASE.APPROVED), sorted. New codes are added as "
                    + "features ship.",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/AuditActionListApiResponse"))))
    public ApiResponse<List<String>> actions() {
        return ApiResponse.success(Arrays.stream(AuditAction.values()).map(AuditAction::code).sorted().toList(),
                "Audit actions retrieved successfully");
    }

    private static Long userTarget(AuditEventView event) {
        return AuditTargetType.USER.name().equals(event.targetType()) ? event.targetId() : null;
    }
}
