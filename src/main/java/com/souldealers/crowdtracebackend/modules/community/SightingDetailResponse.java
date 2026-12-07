package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A sighting as the family or a moderator sees it. The sender's identity is never included. */
public record SightingDetailResponse(long id, LocalDate seenOn, GhanaRegion region, String area, String details,
                                     SightingVerdict verdict, String publicArea, List<Long> photoFileIds,
                                     LocalDateTime createdAt, LocalDateTime checkedAt) {
}
