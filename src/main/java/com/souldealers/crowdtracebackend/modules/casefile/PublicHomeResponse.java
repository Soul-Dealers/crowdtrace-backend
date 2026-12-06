package com.souldealers.crowdtracebackend.modules.casefile;

import java.util.List;

/** The home page sections. No case appears in more than one list. */
public record PublicHomeResponse(List<PublicCaseSummaryResponse> featured,
        List<PublicCaseSummaryResponse> recentlyMissing, List<PublicCaseSummaryResponse> stillMissing,
        List<PublicCaseSummaryResponse> recentlyFoundSafe, long openCount, long foundSafeCount) {}
