package com.souldealers.crowdtracebackend.modules.casefile;

import java.time.LocalDateTime;

/** A case's current feature on the home page. The reason is internal and never shown publicly. */
public record CaseFeatureResponse(Long id, String reason, Long featuredBy, LocalDateTime featuredAt,
        LocalDateTime expiresAt) {}
