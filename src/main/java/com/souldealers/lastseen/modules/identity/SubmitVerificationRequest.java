package com.souldealers.lastseen.modules.identity;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** @param evidenceFileId the caller's own file uploaded with purpose VERIFICATION_EVIDENCE */
public record SubmitVerificationRequest(
        @NotNull VerificationType verificationType,
        @NotNull @Positive Long evidenceFileId) {
}
