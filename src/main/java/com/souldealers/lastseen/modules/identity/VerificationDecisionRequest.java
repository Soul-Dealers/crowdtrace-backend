package com.souldealers.lastseen.modules.identity;

import jakarta.validation.constraints.Size;

public record VerificationDecisionRequest(
        @Size(max = 2000) String reviewNotes) {
}
