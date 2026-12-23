package com.souldealers.lastseen.modules.community;

import com.souldealers.lastseen.modules.casefile.GhanaRegion;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A sighting as the family or a moderator sees it. The sender's identity is never included; senderRecord is for moderators only. */
public record SightingDetailResponse(long id, LocalDate seenOn, GhanaRegion region, String area, String details,
                                     SightingVerdict verdict, String publicArea, List<Long> photoFileIds,
                                     LocalDateTime createdAt, LocalDateTime checkedAt, SightingReason reason,
                                     SenderRecordResponse senderRecord) {
}
