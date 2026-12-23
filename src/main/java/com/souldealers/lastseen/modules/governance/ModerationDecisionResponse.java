package com.souldealers.lastseen.modules.governance;

/** @param resolution REMOVED or DISMISSED */
public record ModerationDecisionResponse(long commentId, String resolution, int resolvedReports) {
}
