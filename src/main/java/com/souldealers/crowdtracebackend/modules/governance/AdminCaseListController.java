package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseListItem;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchQuery;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchService;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSort;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.Gender;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.identity.AdminUserDirectory;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.modules.identity.UserRoles;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import com.souldealers.crowdtracebackend.shared.CursorResponse;
import com.souldealers.crowdtracebackend.shared.SortDirection;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

/** The admin master table of every case in any state. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/cases")
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class AdminCaseListController {
    private static final int DEFAULT_SIZE = 25;

    private final AdminCaseSearchService search;
    private final AdminUserDirectory directory;

    @GetMapping
    @RequiresModerator
    @Operation(summary = "List all cases with filters, keyset-paged",
            description = "Filters combine with AND; multi-valued filters repeat the parameter. Timestamp ranges "
                    + "include From and exclude To (UTC); last-seen dates include both ends. Sorting by a date that "
                    + "can be empty (PUBLISHED, RESOLVED, CLOSED) lists only cases with that date. q is a case id "
                    + "when all digits, otherwise a name fragment of at least 3 characters. reporterEmail is Super "
                    + "Admin only. Pass nextCursor back as cursor with the same sort and direction; size is 1 to 100.",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/AdminCaseListResponse"))))
    public ApiResponse<CursorResponse<AdminCaseListItem>> list(
            Authentication authentication,
            @RequestParam(required = false) AdminCaseSort sort,
            @RequestParam(required = false) SortDirection direction,
            @RequestParam(required = false) Set<ReviewStatus> reviewStatus,
            @RequestParam(required = false) Set<CaseStatus> caseStatus,
            @RequestParam(required = false) Set<GhanaRegion> region,
            @RequestParam(required = false) Set<Gender> gender,
            @RequestParam(required = false) Boolean priorityMinor,
            @RequestParam(required = false) Boolean duplicateFlag,
            @RequestParam(required = false) Integer ageMin,
            @RequestParam(required = false) Integer ageMax,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime submittedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime submittedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime publishedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime publishedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime resolvedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime resolvedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime closedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime closedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime updatedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime updatedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastSeenFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastSeenTo,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String reporterEmail,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + DEFAULT_SIZE) int size) {
        Long reporterId = null;
        if (reporterEmail != null && !reporterEmail.isBlank()) {
            if (authentication.getAuthorities().stream()
                    .noneMatch(a -> UserRoles.SUPER_ADMIN.name().equals(a.getAuthority()))) {
                throw new AccessDeniedException("reporterEmail is Super Admin only");
            }
            OptionalLong id = directory.idByEmail(reporterEmail);
            if (id.isEmpty()) {
                return ApiResponse.success(new CursorResponse<>(List.of(), Math.clamp(size, 1, 100), false, null),
                        "Cases retrieved successfully");
            }
            reporterId = id.getAsLong();
        }
        AdminCaseSearchQuery query = new AdminCaseSearchQuery(sort, direction, reviewStatus, caseStatus, region,
                gender, priorityMinor, duplicateFlag, ageMin, ageMax, submittedFrom, submittedTo, publishedFrom,
                publishedTo, resolvedFrom, resolvedTo, closedFrom, closedTo, updatedFrom, updatedTo, lastSeenFrom,
                lastSeenTo, q, reporterId);
        return ApiResponse.success(search.search(query, cursor, size), "Cases retrieved successfully");
    }
}
