package com.souldealers.lastseen.modules.casefile;

import com.souldealers.lastseen.shared.PagedResponse;
import org.springframework.data.domain.Pageable;

/**
 * A reporter changing their case. Before approval the change applies at once, since a moderator still reviews the
 * case. After approval it waits as a separate edit, and the public keeps seeing the approved version.
 */
public interface CaseEditService {

    ReporterCaseResponse edit(String reporterEmail, Long caseId, EditCaseRequest request);

    /** Waiting edits of live cases, oldest first. */
    PagedResponse<CaseEditSummaryResponse> listPending(Pageable pageable);

    /** The case's waiting edit, or null. */
    CaseEditResponse findPending(Long caseId);

    void approve(String moderatorEmail, Long caseId, Long editId, long expectedEditVersion);

    /** The note is shown to the reporter. */
    void reject(String moderatorEmail, Long caseId, Long editId, long expectedEditVersion, String note);
}
