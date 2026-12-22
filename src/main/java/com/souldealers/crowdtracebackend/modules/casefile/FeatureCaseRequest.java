package com.souldealers.crowdtracebackend.modules.casefile;

import jakarta.validation.constraints.NotNull;

/** Why the case is featured; internal, at most 200 characters after trimming. */
public record FeatureCaseRequest(@NotNull String reason) {}
