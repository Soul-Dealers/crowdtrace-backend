package com.souldealers.lastseen.modules.community;

import jakarta.validation.constraints.NotNull;

/**
 * @param verdict CREDIBLE or NOT_CREDIBLE; UNCHECKED is refused
 * @param publicArea required for CREDIBLE, 1-60 characters after trimming; ignored for NOT_CREDIBLE
 * @param reason optional for NOT_CREDIBLE, shown to the sender; ignored for CREDIBLE
 */
public record MarkSightingRequest(@NotNull(message = "verdict is required") SightingVerdict verdict,
                                  String publicArea, SightingReason reason) {
}
