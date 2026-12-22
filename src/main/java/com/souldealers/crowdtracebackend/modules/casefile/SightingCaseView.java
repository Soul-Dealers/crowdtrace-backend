package com.souldealers.crowdtracebackend.modules.casefile;

import java.time.LocalDate;

/** What the sighting feature may know of a case. {@code open}: approved, not taken down and still missing. */
public record SightingCaseView(long caseId, Long reporterId, boolean open, LocalDate lastSeenDate) {}
