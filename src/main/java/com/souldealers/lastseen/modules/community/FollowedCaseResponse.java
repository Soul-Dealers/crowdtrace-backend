package com.souldealers.lastseen.modules.community;

import com.souldealers.lastseen.modules.casefile.PublicCaseSummaryResponse;

import java.time.LocalDateTime;

public record FollowedCaseResponse(PublicCaseSummaryResponse followedCase, LocalDateTime followedAt) {}
