package com.souldealers.crowdtracebackend.modules.community;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A sender's view of their own sighting: RECEIVED until someone checks it, then CHECKED. Never the verdict. */
public record OwnSightingResponse(long id, LocalDate seenOn, String area, String state, LocalDateTime createdAt) {
}
