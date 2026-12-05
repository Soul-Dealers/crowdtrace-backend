package com.souldealers.crowdtracebackend.modules.operations;

import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/** Aggregate platform analytics for moderators; reading it is not audited. */
@RestController
@RequestMapping("/api/v1/admin/analytics")
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class AnalyticsController {
    private final AnalyticsService analytics;

    AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/overview")
    @RequiresModerator
    @Operation(summary = "Aggregate platform analytics for a date range",
            description = "Moderators and Super Admins. Totals for [from, to) plus each count per time bucket. "
                    + "from is inclusive, to exclusive (UTC); the default is the 30 days ending now. The range must "
                    + "be positive and at most 732 days. Buckets: up to 31 days DAY, up to 182 days WEEK (Monday "
                    + "start), else MONTH; the first point starts at from. region narrows case-linked counts; "
                    + "status emails, deliveries and retention always cover all regions. Only counts, durations "
                    + "(seconds), rates and dates are returned.",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/AnalyticsOverviewApiResponse"))))
    public ApiResponse<AnalyticsOverviewResponse> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) GhanaRegion region) {
        return ApiResponse.success(analytics.overview(from, to, region), "Analytics retrieved successfully");
    }
}
