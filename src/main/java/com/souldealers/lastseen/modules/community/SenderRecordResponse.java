package com.souldealers.lastseen.modules.community;

import java.time.LocalDate;

/** How long an unnamed sender has been a member and how many of their sightings were judged credible. */
public record SenderRecordResponse(LocalDate memberSince, long helped) {
}
