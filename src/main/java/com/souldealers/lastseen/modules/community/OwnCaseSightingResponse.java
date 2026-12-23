package com.souldealers.lastseen.modules.community;

/** A sender's own sighting with the public case it was sent to. */
public record OwnCaseSightingResponse(long caseId, String caseFullName, OwnSightingResponse sighting) {
}
