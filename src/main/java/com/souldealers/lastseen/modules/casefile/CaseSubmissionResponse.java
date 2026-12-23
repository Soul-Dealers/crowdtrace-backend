package com.souldealers.lastseen.modules.casefile;

import java.time.LocalDateTime;

public record CaseSubmissionResponse(Long caseId, ReviewStatus reviewStatus, LocalDateTime submittedAt) {
}
