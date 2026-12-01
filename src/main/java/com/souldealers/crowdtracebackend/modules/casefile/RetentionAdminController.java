package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.modules.identity.RequiresSuperAdmin;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a Super Admin check what retention cleanup would delete before switching {@code crowdtrace.retention.mode}
 * to DELETE. Reads ids and counts only, so it is not audited.
 */
@RestController
@RequestMapping("/api/v1/admin/retention")
@Tag(name = "Administration", description = "Verification administration endpoints")
@SecurityRequirement(name = "bearerAuth")
public class RetentionAdminController {
    private final CaseRetentionService retentionService;
    private final RetentionMode mode;

    public RetentionAdminController(CaseRetentionService retentionService,
                                    @Value("${crowdtrace.retention.mode:DRY_RUN}") RetentionMode mode) {
        this.retentionService = retentionService;
        this.mode = mode;
    }

    @GetMapping("/preview")
    @RequiresSuperAdmin
    @Operation(summary = "Preview what the next retention run would clean",
            description = "Cases whose sensitive data is due for deletion now, with the reason, the date the window "
                    + "started, whether sensitive details exist and how many live report files they have. A "
                    + "snapshot: a later run uses later cutoffs and skips cases reopened or restored in between. "
                    + "mode is the configured crowdtrace.retention.mode.",
            tags = "Administration",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/RetentionPreviewApiResponse"))))
    public ApiResponse<RetentionPreviewResponse> preview() {
        return ApiResponse.success(RetentionPreviewResponse.of(mode, retentionService.preview()),
                "Retention preview retrieved successfully");
    }
}
