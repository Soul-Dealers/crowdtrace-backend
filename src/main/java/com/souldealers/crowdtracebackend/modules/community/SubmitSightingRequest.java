package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/**
 * @param area free text, trimmed, 1-80 characters
 * @param details free text, trimmed, 1-1000 characters
 * @param photoFileIds the caller's own uploaded SIGHTING_PHOTO files, at most 3; null or empty for none
 */
public record SubmitSightingRequest(
        @NotNull(message = "seenOn is required") LocalDate seenOn,
        @NotNull(message = "region is required") GhanaRegion region,
        @NotNull(message = "area is required") String area,
        @NotNull(message = "details is required") String details,
        List<@NotNull(message = "photoFileIds must not contain null") Long> photoFileIds) {
}
