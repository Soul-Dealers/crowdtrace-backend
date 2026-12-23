package com.souldealers.lastseen.modules.governance;

import com.souldealers.lastseen.modules.casefile.CaseEditResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.souldealers.lastseen.modules.casefile.AdminCaseResponse;
import com.souldealers.lastseen.modules.casefile.DuplicateMatchResponse;

import java.util.List;

/**
 * Everything a moderator needs to decide, read from one snapshot. {@code caseDetails.version} is the
 * {@code expectedCaseVersion} for a decision. Files appear once, as {@code evidence}; the admin projection's own
 * file list is left out of the JSON. History is oldest first.
 * {@code pendingEdit} is the reporter's waiting change to the approved case, or null.
 */
public record ReviewCaseDetailResponse(
        @JsonIgnoreProperties("files") AdminCaseResponse caseDetails,
        List<ReviewEvidenceResponse> evidence,
        List<DuplicateMatchResponse> duplicateMatches,
        List<CaseReviewHistoryResponse> reviewHistory,
        CaseEditResponse pendingEdit) {}
