package com.souldealers.crowdtracebackend.modules.governance;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** A report as moderators see it, open or resolved. */
public record ContentReportView(long id, long reporterId, ReportReason reason,
                                @Schema(nullable = true) String details, String status,
                                @Schema(nullable = true) String resolution, @Schema(nullable = true) Long moderatorId,
                                @Schema(nullable = true) String resolutionNotes, LocalDateTime createdAt,
                                @Schema(nullable = true) LocalDateTime resolvedAt) {
}
